package ssms.controller.reflection.compiler;

import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Zero-dependency JVM ClassFile emitter (Java 11 / major version 55) that compiles
 * reflection bindings into real {@code .class} bytecode in memory.
 *
 * <p>Uses only {@code byte[]} buffers (no {@code java.io.ByteArrayOutputStream} or
 * {@code DataOutputStream}) so it complies strictly with Starsector's
 * {@code ScriptClassLoader} whitelist.</p>
 *
 * <p>Capabilities:
 * <ul>
 *   <li>Direct {@code invokevirtual}, {@code invokeinterface}, {@code invokestatic}
 *       for accessible methods — including obfuscated classes named after Java keywords
 *       (e.g. {@code com/fs/starfarer/ui/impl/class}, {@code com/fs/starfarer/combat/B/new})
 *       and non-ASCII method names (e.g. {@code Ò00000}).</li>
 *   <li>Direct {@code new} + {@code invokespecial <init>} for accessible constructors.</li>
 *   <li>Direct {@code getfield}/{@code putfield}/{@code getstatic}/{@code putstatic}
 *       for accessible fields.</li>
 *   <li>{@code private static final MethodHandle} + {@code invokeExact} for {@code private}
 *       or {@code protected} members that JVM access control prohibits calling directly
 *       from another class; HotSpot C2 treats {@code static final MethodHandle} as a
 *       constant and inlines {@code invokeExact} with zero boxing and native-field speed.</li>
 * </ul>
 * </p>
 */
public final class BridgeClassEmitter {

    public enum BindingKind {
        DIRECT_VIRTUAL,
        DIRECT_INTERFACE,
        DIRECT_STATIC,
        DIRECT_CONSTRUCTOR,
        DIRECT_GETFIELD,
        DIRECT_PUTFIELD,
        DIRECT_GETSTATIC,
        DIRECT_PUTSTATIC,
        HANDLE_INVOKE_EXACT
    }

    public static final class MethodBinding {
        public final String ifaceMethodName;
        public final Class<?>[] ifaceParamTypes;
        public final Class<?> ifaceReturnType;

        public final BindingKind kind;

        // For direct bytecode bindings
        public final String ownerInternalName;
        public final String memberName;
        public final Class<?>[] targetParamTypes; // for methods/ctors
        public final Class<?> targetReturnType;   // for methods/ctors (or field type)

        // For HANDLE_INVOKE_EXACT bindings
        public final int handleIndex;
        public final String handleInvokeDescriptor;

        private MethodBinding(
                String ifaceMethodName, Class<?>[] ifaceParamTypes, Class<?> ifaceReturnType,
                BindingKind kind,
                String ownerInternalName, String memberName,
                Class<?>[] targetParamTypes, Class<?> targetReturnType,
                int handleIndex, String handleInvokeDescriptor) {
            this.ifaceMethodName = ifaceMethodName;
            this.ifaceParamTypes = ifaceParamTypes;
            this.ifaceReturnType = ifaceReturnType;
            this.kind = kind;
            this.ownerInternalName = ownerInternalName;
            this.memberName = memberName;
            this.targetParamTypes = targetParamTypes;
            this.targetReturnType = targetReturnType;
            this.handleIndex = handleIndex;
            this.handleInvokeDescriptor = handleInvokeDescriptor;
        }

        public static MethodBinding directMethod(
                String ifaceMethodName, Class<?>[] ifaceParamTypes, Class<?> ifaceReturnType,
                BindingKind kind, String ownerInternalName, String memberName,
                Class<?>[] targetParamTypes, Class<?> targetReturnType) {
            return new MethodBinding(ifaceMethodName, ifaceParamTypes, ifaceReturnType,
                    kind, ownerInternalName, memberName, targetParamTypes, targetReturnType, -1, null);
        }

        public static MethodBinding directField(
                String ifaceMethodName, Class<?>[] ifaceParamTypes, Class<?> ifaceReturnType,
                BindingKind kind, String ownerInternalName, String fieldName, Class<?> fieldType) {
            return new MethodBinding(ifaceMethodName, ifaceParamTypes, ifaceReturnType,
                    kind, ownerInternalName, fieldName, null, fieldType, -1, null);
        }

        public static MethodBinding handleInvokeExact(
                String ifaceMethodName, Class<?>[] ifaceParamTypes, Class<?> ifaceReturnType,
                int handleIndex, String handleInvokeDescriptor) {
            return new MethodBinding(ifaceMethodName, ifaceParamTypes, ifaceReturnType,
                    BindingKind.HANDLE_INVOKE_EXACT, null, null, null, null, handleIndex, handleInvokeDescriptor);
        }
    }

    // Minimal growable byte buffer (avoids java.io.ByteArrayOutputStream, blocked by ScriptClassLoader)
    static final class ByteBuf {
        private byte[] buf = new byte[1024];
        private int len = 0;

        void ensure(int extra) {
            if (len + extra > buf.length) {
                int newCap = Math.max(buf.length * 2, len + extra);
                buf = Arrays.copyOf(buf, newCap);
            }
        }

        void u1(int v) {
            ensure(1);
            buf[len++] = (byte) v;
        }

        void u2(int v) {
            ensure(2);
            buf[len++] = (byte) (v >>> 8);
            buf[len++] = (byte) v;
        }

        void u4(int v) {
            ensure(4);
            buf[len++] = (byte) (v >>> 24);
            buf[len++] = (byte) (v >>> 16);
            buf[len++] = (byte) (v >>> 8);
            buf[len++] = (byte) v;
        }

        void bytes(byte[] b) {
            ensure(b.length);
            System.arraycopy(b, 0, buf, len, b.length);
            len += b.length;
        }

        void bytes(ByteBuf other) {
            ensure(other.len);
            System.arraycopy(other.buf, 0, buf, len, other.len);
            len += other.len;
        }

        int size() {
            return len;
        }

        byte[] toByteArray() {
            return Arrays.copyOf(buf, len);
        }
    }

    static final class ConstantPool {
        private final ByteBuf data = new ByteBuf();
        private int count = 1;
        private final Map<String, Integer> utf8Map = new HashMap<>();
        private final Map<Integer, Integer> classMap = new HashMap<>();
        private final Map<Long, Integer> natMap = new HashMap<>();
        private final Map<Long, Integer> refMap = new HashMap<>();

        int utf8(String s) {
            Integer idx = utf8Map.get(s);
            if (idx != null) return idx;
            byte[] encoded = encodeModifiedUtf8(s);
            int id = count++;
            data.u1(1); // CONSTANT_Utf8
            data.u2(encoded.length);
            data.bytes(encoded);
            utf8Map.put(s, id);
            return id;
        }

        int classInfo(String internalName) {
            int nameIdx = utf8(internalName);
            Integer idx = classMap.get(nameIdx);
            if (idx != null) return idx;
            int id = count++;
            data.u1(7); // CONSTANT_Class
            data.u2(nameIdx);
            classMap.put(nameIdx, id);
            return id;
        }

        int nameAndType(String name, String desc) {
            int nIdx = utf8(name);
            int dIdx = utf8(desc);
            long key = (((long) nIdx) << 32) | (dIdx & 0xFFFFFFFFL);
            Integer idx = natMap.get(key);
            if (idx != null) return idx;
            int id = count++;
            data.u1(12); // CONSTANT_NameAndType
            data.u2(nIdx);
            data.u2(dIdx);
            natMap.put(key, id);
            return id;
        }

        private int memberRef(int tag, String owner, String name, String desc) {
            int cIdx = classInfo(owner);
            int ntIdx = nameAndType(name, desc);
            long key = (((long) tag) << 48) | (((long) cIdx) << 24) | (ntIdx & 0xFFFFFFL);
            Integer idx = refMap.get(key);
            if (idx != null) return idx;
            int id = count++;
            data.u1(tag);
            data.u2(cIdx);
            data.u2(ntIdx);
            refMap.put(key, id);
            return id;
        }

        int fieldRef(String owner, String name, String desc) {
            return memberRef(9, owner, name, desc);
        }

        int methodRef(String owner, String name, String desc) {
            return memberRef(10, owner, name, desc);
        }

        int interfaceMethodRef(String owner, String name, String desc) {
            return memberRef(11, owner, name, desc);
        }

        int intConst(int val) {
            int id = count++;
            data.u1(3); // CONSTANT_Integer
            data.u4(val);
            return id;
        }

        void writeTo(ByteBuf out) {
            out.u2(count);
            out.bytes(data);
        }

        // Standard JVM Modified UTF-8 encoding (handles non-ASCII obfuscated names like Ò00000, ÔØO000)
        private static byte[] encodeModifiedUtf8(String s) {
            ByteBuf out = new ByteBuf();
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c >= 0x0001 && c <= 0x007F) {
                    out.u1(c);
                } else if (c <= 0x07FF) {
                    out.u1(0xC0 | ((c >> 6) & 0x1F));
                    out.u1(0x80 | (c & 0x3F));
                } else {
                    out.u1(0xE0 | ((c >> 12) & 0x0F));
                    out.u1(0x80 | ((c >> 6) & 0x3F));
                    out.u1(0x80 | (c & 0x3F));
                }
            }
            return out.toByteArray();
        }
    }

    public static String internalName(Class<?> cls) {
        if (cls.isArray()) {
            return descriptor(cls);
        }
        return cls.getName().replace('.', '/');
    }

    public static String descriptor(Class<?> cls) {
        if (cls == void.class) return "V";
        if (cls == boolean.class) return "Z";
        if (cls == byte.class) return "B";
        if (cls == char.class) return "C";
        if (cls == short.class) return "S";
        if (cls == int.class) return "I";
        if (cls == float.class) return "F";
        if (cls == long.class) return "J";
        if (cls == double.class) return "D";
        if (cls.isArray()) return cls.getName().replace('.', '/');
        return "L" + cls.getName().replace('.', '/') + ";";
    }

    public static String methodDescriptor(Class<?>[] params, Class<?> ret) {
        StringBuilder sb = new StringBuilder("(");
        for (Class<?> p : params) {
            sb.append(descriptor(p));
        }
        sb.append(")").append(descriptor(ret));
        return sb.toString();
    }

    private static int slotSize(Class<?> cls) {
        return (cls == long.class || cls == double.class) ? 2 : 1;
    }

    private static void emitLoad(ByteBuf code, Class<?> type, int slot) {
        if (type == boolean.class || type == byte.class || type == char.class || type == short.class || type == int.class) {
            if (slot <= 3) code.u1(0x1a + slot); // iload_0..3
            else { code.u1(0x15); code.u1(slot); }
        } else if (type == long.class) {
            if (slot <= 3) code.u1(0x1e + slot); // lload_0..3
            else { code.u1(0x16); code.u1(slot); }
        } else if (type == float.class) {
            if (slot <= 3) code.u1(0x22 + slot); // fload_0..3
            else { code.u1(0x17); code.u1(slot); }
        } else if (type == double.class) {
            if (slot <= 3) code.u1(0x26 + slot); // dload_0..3
            else { code.u1(0x18); code.u1(slot); }
        } else {
            if (slot <= 3) code.u1(0x2a + slot); // aload_0..3
            else { code.u1(0x19); code.u1(slot); }
        }
    }

    private static void emitReturn(ByteBuf code, Class<?> type) {
        if (type == void.class) code.u1(0xb1); // return
        else if (type == boolean.class || type == byte.class || type == char.class || type == short.class || type == int.class) code.u1(0xac); // ireturn
        else if (type == long.class) code.u1(0xad); // lreturn
        else if (type == float.class) code.u1(0xae); // freturn
        else if (type == double.class) code.u1(0xaf); // dreturn
        else code.u1(0xb0); // areturn
    }

    private static void emitPushInt(ByteBuf code, ConstantPool cp, int value) {
        if (value >= -1 && value <= 5) {
            code.u1(0x03 + value); // iconst_m1..5
        } else if (value >= Byte.MIN_VALUE && value <= Byte.MAX_VALUE) {
            code.u1(0x10); // bipush
            code.u1(value & 0xFF);
        } else if (value >= Short.MIN_VALUE && value <= Short.MAX_VALUE) {
            code.u1(0x11); // sipush
            code.u2(value & 0xFFFF);
        } else {
            int idx = cp.intConst(value);
            code.u1(0x13); // ldc_w
            code.u2(idx);
        }
    }

    private static void emitCastIfNeeded(ByteBuf code, ConstantPool cp, Class<?> from, Class<?> to) {
        if (from.isPrimitive() || to.isPrimitive()) return;
        if (!to.isAssignableFrom(from)) {
            code.u1(0xc0); // checkcast
            code.u2(cp.classInfo(internalName(to)));
        }
    }

    private static void emitCastIfNeeded(ByteBuf code, ConstantPool cp, Class<?> from, String toInternalName) {
        if (from.isPrimitive()) return;
        if (!internalName(from).equals(toInternalName) && !toInternalName.equals("java/lang/Object")) {
            code.u1(0xc0); // checkcast
            code.u2(cp.classInfo(toInternalName));
        }
    }

    /**
     * Emits a complete JVM {@code .class} file implementing {@code iface}.
     *
     * @param generatedInternalName Internal JVM class name (e.g. {@code ssms/controller/reflection/compiler/CombatStateBridge$Impl_1})
     * @param iface                 Interface that the generated class implements
     * @param bindings              Method bindings covering every abstract method of {@code iface}
     * @param handleCount           Number of {@code private static final MethodHandle} fields needed
     * @param handleBatchId         Batch ID used in {@code <clinit>} to claim handles from {@link BridgeCompiler#claimHandles(int)}
     */
    public static byte[] emit(
            String generatedInternalName,
            Class<?> iface,
            List<MethodBinding> bindings,
            int handleCount,
            int handleBatchId) {

        ConstantPool cp = new ConstantPool();
        int thisClassIdx = cp.classInfo(generatedInternalName);
        int superClassIdx = cp.classInfo("java/lang/Object");
        int ifaceClassIdx = cp.classInfo(internalName(iface));
        int codeAttrNameIdx = cp.utf8("Code");

        String mhDesc = descriptor(MethodHandle.class);
        String compilerInternal = internalName(BridgeCompiler.class);

        // Pre-build fields: private static final MethodHandle mh_0 .. mh_(handleCount-1)
        ByteBuf fieldsBuf = new ByteBuf();
        fieldsBuf.u2(handleCount);
        for (int i = 0; i < handleCount; i++) {
            fieldsBuf.u2(0x001A); // ACC_PRIVATE | ACC_STATIC | ACC_FINAL
            fieldsBuf.u2(cp.utf8("mh_" + i));
            fieldsBuf.u2(cp.utf8(mhDesc));
            fieldsBuf.u2(0); // attributes_count
        }

        // Methods: <init>, optional <clinit>, plus one method per binding
        int methodCount = 1 + (handleCount > 0 ? 1 : 0) + bindings.size();
        ByteBuf methodsBuf = new ByteBuf();
        methodsBuf.u2(methodCount);

        // 1. Default public constructor: public <init>() { super(); }
        {
            ByteBuf code = new ByteBuf();
            code.u1(0x2a); // aload_0
            code.u1(0xb7); // invokespecial Object.<init>()V
            code.u2(cp.methodRef("java/lang/Object", "<init>", "()V"));
            code.u1(0xb1); // return
            writeMethod(methodsBuf, cp, codeAttrNameIdx, 0x0001, "<init>", "()V", 1, 1, code);
        }

        // 2. Optional <clinit> to bind private static final MethodHandle[] once on class load
        if (handleCount > 0) {
            ByteBuf code = new ByteBuf();
            emitPushInt(code, cp, handleBatchId);
            code.u1(0xb8); // invokestatic BridgeCompiler.claimHandles(I)[Ljava/lang/invoke/MethodHandle;
            code.u2(cp.methodRef(compilerInternal, "claimHandles", "(I)[Ljava/lang/invoke/MethodHandle;"));
            code.u1(0x4b); // astore_0
            for (int i = 0; i < handleCount; i++) {
                code.u1(0x2a); // aload_0
                emitPushInt(code, cp, i);
                code.u1(0x32); // aaload
                code.u1(0xb3); // putstatic generatedInternalName.mh_i : MethodHandle
                code.u2(cp.fieldRef(generatedInternalName, "mh_" + i, mhDesc));
            }
            code.u1(0xb1); // return
            writeMethod(methodsBuf, cp, codeAttrNameIdx, 0x0008, "<clinit>", "()V", 4, 1, code);
        }

        // 3. Interface method implementations
        for (MethodBinding b : bindings) {
            String ifaceDesc = methodDescriptor(b.ifaceParamTypes, b.ifaceReturnType);
            ByteBuf code = new ByteBuf();
            int maxLocals = 1; // slot 0 = this
            for (Class<?> p : b.ifaceParamTypes) {
                maxLocals += slotSize(p);
            }
            int maxStack = 2; // baseline headroom

            switch (b.kind) {
                case DIRECT_VIRTUAL, DIRECT_INTERFACE -> {
                    // Param 0 of interface method is the receiver object
                    emitLoad(code, b.ifaceParamTypes[0], 1);
                    emitCastIfNeeded(code, cp, b.ifaceParamTypes[0], b.ownerInternalName);
                    int slot = 1 + slotSize(b.ifaceParamTypes[0]);
                    for (int i = 1; i < b.ifaceParamTypes.length; i++) {
                        emitLoad(code, b.ifaceParamTypes[i], slot);
                        emitCastIfNeeded(code, cp, b.ifaceParamTypes[i], b.targetParamTypes[i - 1]);
                        slot += slotSize(b.ifaceParamTypes[i]);
                    }
                    String targetDesc = methodDescriptor(b.targetParamTypes, b.targetReturnType);
                    if (b.kind == BindingKind.DIRECT_VIRTUAL) {
                        code.u1(0xb6); // invokevirtual
                        code.u2(cp.methodRef(b.ownerInternalName, b.memberName, targetDesc));
                    } else {
                        code.u1(0xb9); // invokeinterface
                        code.u2(cp.interfaceMethodRef(b.ownerInternalName, b.memberName, targetDesc));
                        int argSlots = 1;
                        for (Class<?> tp : b.targetParamTypes) argSlots += slotSize(tp);
                        code.u1(argSlots);
                        code.u1(0);
                    }
                    emitReturnAdjustment(code, cp, b.targetReturnType, b.ifaceReturnType);
                    maxStack = Math.max(4, maxLocals + 2);
                }
                case DIRECT_STATIC -> {
                    int slot = 1;
                    for (int i = 0; i < b.ifaceParamTypes.length; i++) {
                        emitLoad(code, b.ifaceParamTypes[i], slot);
                        emitCastIfNeeded(code, cp, b.ifaceParamTypes[i], b.targetParamTypes[i]);
                        slot += slotSize(b.ifaceParamTypes[i]);
                    }
                    String targetDesc = methodDescriptor(b.targetParamTypes, b.targetReturnType);
                    code.u1(0xb8); // invokestatic
                    code.u2(cp.methodRef(b.ownerInternalName, b.memberName, targetDesc));
                    emitReturnAdjustment(code, cp, b.targetReturnType, b.ifaceReturnType);
                    maxStack = Math.max(4, maxLocals + 2);
                }
                case DIRECT_CONSTRUCTOR -> {
                    code.u1(0xbb); // new owner
                    code.u2(cp.classInfo(b.ownerInternalName));
                    code.u1(0x59); // dup
                    int slot = 1;
                    for (int i = 0; i < b.ifaceParamTypes.length; i++) {
                        emitLoad(code, b.ifaceParamTypes[i], slot);
                        emitCastIfNeeded(code, cp, b.ifaceParamTypes[i], b.targetParamTypes[i]);
                        slot += slotSize(b.ifaceParamTypes[i]);
                    }
                    String ctorDesc = methodDescriptor(b.targetParamTypes, void.class);
                    code.u1(0xb7); // invokespecial <init>
                    code.u2(cp.methodRef(b.ownerInternalName, "<init>", ctorDesc));
                    if (!b.ifaceReturnType.isAssignableFrom(b.targetReturnType)) {
                        code.u1(0xc0);
                        code.u2(cp.classInfo(internalName(b.ifaceReturnType)));
                    }
                    emitReturn(code, b.ifaceReturnType);
                    maxStack = Math.max(6, maxLocals + 4);
                }
                case DIRECT_GETFIELD -> {
                    emitLoad(code, b.ifaceParamTypes[0], 1);
                    emitCastIfNeeded(code, cp, b.ifaceParamTypes[0], b.ownerInternalName);
                    code.u1(0xb4); // getfield
                    code.u2(cp.fieldRef(b.ownerInternalName, b.memberName, descriptor(b.targetReturnType)));
                    emitReturnAdjustment(code, cp, b.targetReturnType, b.ifaceReturnType);
                    maxStack = 4;
                }
                case DIRECT_PUTFIELD -> {
                    emitLoad(code, b.ifaceParamTypes[0], 1);
                    emitCastIfNeeded(code, cp, b.ifaceParamTypes[0], b.ownerInternalName);
                    emitLoad(code, b.ifaceParamTypes[1], 1 + slotSize(b.ifaceParamTypes[0]));
                    emitCastIfNeeded(code, cp, b.ifaceParamTypes[1], b.targetReturnType);
                    code.u1(0xb5); // putfield
                    code.u2(cp.fieldRef(b.ownerInternalName, b.memberName, descriptor(b.targetReturnType)));
                    code.u1(0xb1); // return
                    maxStack = 4;
                }
                case DIRECT_GETSTATIC -> {
                    code.u1(0xb2); // getstatic
                    code.u2(cp.fieldRef(b.ownerInternalName, b.memberName, descriptor(b.targetReturnType)));
                    emitReturnAdjustment(code, cp, b.targetReturnType, b.ifaceReturnType);
                    maxStack = 4;
                }
                case DIRECT_PUTSTATIC -> {
                    emitLoad(code, b.ifaceParamTypes[0], 1);
                    emitCastIfNeeded(code, cp, b.ifaceParamTypes[0], b.targetReturnType);
                    code.u1(0xb3); // putstatic
                    code.u2(cp.fieldRef(b.ownerInternalName, b.memberName, descriptor(b.targetReturnType)));
                    code.u1(0xb1); // return
                    maxStack = 4;
                }
                case HANDLE_INVOKE_EXACT -> {
                    code.u1(0xb2); // getstatic mh_i
                    code.u2(cp.fieldRef(generatedInternalName, "mh_" + b.handleIndex, mhDesc));
                    int slot = 1;
                    for (Class<?> p : b.ifaceParamTypes) {
                        emitLoad(code, p, slot);
                        slot += slotSize(p);
                    }
                    code.u1(0xb6); // invokevirtual MethodHandle.invokeExact
                    code.u2(cp.methodRef("java/lang/invoke/MethodHandle", "invokeExact", b.handleInvokeDescriptor));
                    emitReturn(code, b.ifaceReturnType);
                    maxStack = Math.max(4, maxLocals + 3);
                }
            }

            writeMethod(methodsBuf, cp, codeAttrNameIdx, 0x0001, b.ifaceMethodName, ifaceDesc, maxStack, maxLocals, code);
        }

        // Assemble final .class file
        ByteBuf out = new ByteBuf();
        out.u4(0xCAFEBABE);
        out.u2(0);  // minor_version
        out.u2(55); // major_version (Java 11, compatible with Java 11..21; straight-line code needs no StackMapTable)
        cp.writeTo(out);
        out.u2(0x0031); // ACC_PUBLIC | ACC_FINAL | ACC_SUPER
        out.u2(thisClassIdx);
        out.u2(superClassIdx);
        out.u2(1); // interfaces_count
        out.u2(ifaceClassIdx);
        out.bytes(fieldsBuf);
        out.bytes(methodsBuf);
        out.u2(0); // class attributes_count
        return out.toByteArray();
    }

    private static void emitReturnAdjustment(ByteBuf code, ConstantPool cp, Class<?> actualRet, Class<?> ifaceRet) {
        if (ifaceRet == void.class) {
            if (actualRet != void.class) {
                code.u1(slotSize(actualRet) == 2 ? 0x58 : 0x57); // pop2 / pop
            }
            code.u1(0xb1);
        } else {
            emitCastIfNeeded(code, cp, actualRet, ifaceRet);
            emitReturn(code, ifaceRet);
        }
    }

    private static void writeMethod(
            ByteBuf out, ConstantPool cp, int codeAttrNameIdx,
            int accessFlags, String name, String desc,
            int maxStack, int maxLocals, ByteBuf code) {
        out.u2(accessFlags);
        out.u2(cp.utf8(name));
        out.u2(cp.utf8(desc));
        out.u2(1); // 1 attribute: Code
        out.u2(codeAttrNameIdx);
        int attrLen = 2 + 2 + 4 + code.size() + 2 + 2;
        out.u4(attrLen);
        out.u2(maxStack);
        out.u2(maxLocals);
        out.u4(code.size());
        out.bytes(code);
        out.u2(0); // exception_table_length
        out.u2(0); // code attributes_count
    }
}
