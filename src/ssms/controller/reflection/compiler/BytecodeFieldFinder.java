package ssms.controller.reflection.compiler;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Minimal, zero-dependency JVM classfile reader that resolves obfuscated Starsector
 * fields semantically by inspecting the bytecode of named methods (e.g. finding which
 * field {@code DialogBase.setAbsorbOutsideEvents(boolean)} writes to, or which field
 * {@code CoreUI.showAbilityBar()} reads).
 *
 * <p>Uses only {@code java.io.InputStream} and {@code java.io.IOException}, both of
 * which are whitelisted by Starsector's {@code ScriptClassLoader}.</p>
 */
public final class BytecodeFieldFinder {

    public static final class FieldRef {
        public final String ownerInternalName;
        public final String fieldName;
        public final String fieldDescriptor;
        public final int opcode; // 0xb2 getstatic, 0xb3 putstatic, 0xb4 getfield, 0xb5 putfield

        public FieldRef(String ownerInternalName, String fieldName, String fieldDescriptor, int opcode) {
            this.ownerInternalName = ownerInternalName;
            this.fieldName = fieldName;
            this.fieldDescriptor = fieldDescriptor;
            this.opcode = opcode;
        }

        @Override
        public String toString() {
            return ownerInternalName + "." + fieldName + ":" + fieldDescriptor;
        }
    }

    /**
     * Reads the bytecode of {@code targetClass.methodName} (matching optional {@code methodDescriptor}
     * if non-null) and returns all field references ({@code getfield}/{@code putfield}/{@code getstatic}/{@code putstatic})
     * encountered in bytecode order.
     */
    public static List<FieldRef> findFieldRefsInMethod(
            Class<?> targetClass, String methodName, String methodDescriptor) throws IOException {
        byte[] classBytes = readClassBytes(targetClass);
        return parseFieldRefs(classBytes, methodName, methodDescriptor);
    }

    /**
     * Convenience helper for simple setters/getters: returns the unique field written by
     * {@code putfield} (or {@code putstatic}) inside {@code targetClass.methodName}.
     */
    public static String findUniqueFieldWrittenBy(Class<?> targetClass, String methodName, String methodDescriptor) throws IOException {
        List<FieldRef> refs = findFieldRefsInMethod(targetClass, methodName, methodDescriptor);
        String ownerInternal = BridgeClassEmitter.internalName(targetClass);
        String found = null;
        for (FieldRef ref : refs) {
            if ((ref.opcode == 0xb5 || ref.opcode == 0xb3) && ref.ownerInternalName.equals(ownerInternal)) {
                if (found != null && !found.equals(ref.fieldName)) {
                    throw new IllegalStateException("Multiple fields written by " + ownerInternal + "." + methodName + ": " + found + ", " + ref.fieldName);
                }
                found = ref.fieldName;
            }
        }
        if (found == null) {
            throw new IllegalStateException("No field written by " + ownerInternal + "." + methodName);
        }
        return found;
    }

    private static byte[] readClassBytes(Class<?> cls) throws IOException {
        String resource = cls.getName().replace('.', '/') + ".class";
        ClassLoader cl = cls.getClassLoader();
        if (cl == null) {
            cl = Thread.currentThread().getContextClassLoader();
        }
        try (InputStream in = cl.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("Classfile resource not found: " + resource);
            }
            byte[] buf = new byte[8192];
            int len = 0;
            int n;
            while ((n = in.read(buf, len, buf.length - len)) != -1) {
                len += n;
                if (len == buf.length) {
                    buf = Arrays.copyOf(buf, buf.length * 2);
                }
            }
            return Arrays.copyOf(buf, len);
        }
    }

    private static int u1(byte[] b, int p) { return b[p] & 0xFF; }
    private static int u2(byte[] b, int p) { return ((b[p] & 0xFF) << 8) | (b[p + 1] & 0xFF); }
    private static int u4(byte[] b, int p) {
        return ((b[p] & 0xFF) << 24) | ((b[p + 1] & 0xFF) << 16) | ((b[p + 2] & 0xFF) << 8) | (b[p + 3] & 0xFF);
    }

    private static List<FieldRef> parseFieldRefs(byte[] data, String targetMethod, String targetDesc) {
        int pos = 8; // skip magic + minor + major
        int cpCount = u2(data, pos);
        pos += 2;

        String[] utf8 = new String[cpCount];
        int[] cpA = new int[cpCount];
        int[] cpB = new int[cpCount];
        int[] cpTag = new int[cpCount];

        for (int i = 1; i < cpCount; i++) {
            int tag = u1(data, pos++);
            cpTag[i] = tag;
            switch (tag) {
                case 1 -> { // Utf8
                    int len = u2(data, pos);
                    pos += 2;
                    utf8[i] = decodeModifiedUtf8(data, pos, len);
                    pos += len;
                }
                case 3, 4 -> pos += 4;
                case 5, 6 -> { pos += 8; i++; }
                case 7, 8, 16, 19, 20 -> { cpA[i] = u2(data, pos); pos += 2; }
                case 9, 10, 11, 12, 17, 18 -> {
                    cpA[i] = u2(data, pos);
                    cpB[i] = u2(data, pos + 2);
                    pos += 4;
                }
                case 15 -> pos += 3;
                default -> throw new IllegalStateException("Unsupported constant pool tag: " + tag);
            }
        }

        pos += 6; // access, this_class, super_class
        int ifaceCount = u2(data, pos);
        pos += 2 + 2 * ifaceCount;

        int fieldsCount = u2(data, pos);
        pos += 2;
        for (int i = 0; i < fieldsCount; i++) {
            pos += 6;
            int attrs = u2(data, pos);
            pos += 2;
            for (int a = 0; a < attrs; a++) {
                int attrLen = u4(data, pos + 2);
                pos += 6 + attrLen;
            }
        }

        int methodsCount = u2(data, pos);
        pos += 2;
        List<FieldRef> out = new ArrayList<>();
        for (int i = 0; i < methodsCount; i++) {
            int nameIdx = u2(data, pos + 2);
            int descIdx = u2(data, pos + 4);
            int attrs = u2(data, pos + 6);
            pos += 8;
            boolean match = targetMethod.equals(utf8[nameIdx])
                    && (targetDesc == null || targetDesc.equals(utf8[descIdx]));
            for (int a = 0; a < attrs; a++) {
                int attrNameIdx = u2(data, pos);
                int attrLen = u4(data, pos + 2);
                pos += 6;
                if (match && "Code".equals(utf8[attrNameIdx])) {
                    int codeLen = u4(data, pos + 4);
                    scanCodeForFieldRefs(data, pos + 8, codeLen, cpTag, cpA, cpB, utf8, out);
                }
                pos += attrLen;
            }
        }
        return out;
    }

    private static void scanCodeForFieldRefs(
            byte[] data, int start, int length,
            int[] cpTag, int[] cpA, int[] cpB, String[] utf8,
            List<FieldRef> out) {
        int pc = 0;
        while (pc < length) {
            int op = u1(data, start + pc);
            if (op >= 0xb2 && op <= 0xb5) { // getstatic, putstatic, getfield, putfield
                int idx = u2(data, start + pc + 1);
                if (cpTag[idx] == 9) {
                    String owner = utf8[cpA[cpA[idx]]];
                    int nat = cpB[idx];
                    String fname = utf8[cpA[nat]];
                    String fdesc = utf8[cpB[nat]];
                    out.add(new FieldRef(owner, fname, fdesc, op));
                }
            }
            pc += instructionLength(data, start, pc, op);
        }
    }

    private static int instructionLength(byte[] data, int start, int pc, int op) {
        if (op == 0xaa) { // tableswitch
            int p = pc + 1;
            p += (4 - (p % 4)) % 4;
            int low = u4(data, start + p + 4);
            int high = u4(data, start + p + 8);
            return (p + 12 + 4 * (high - low + 1)) - pc;
        }
        if (op == 0xab) { // lookupswitch
            int p = pc + 1;
            p += (4 - (p % 4)) % 4;
            int npairs = u4(data, start + p + 4);
            return (p + 8 + 8 * npairs) - pc;
        }
        if (op == 0xc4) { // wide
            int sub = u1(data, start + pc + 1);
            return sub == 0x84 ? 6 : 4;
        }
        return switch (op) {
            case 0x10, 0x12, 0x15, 0x16, 0x17, 0x18, 0x19, 0x36, 0x37, 0x38, 0x39, 0x3a, 0xa9, 0xbc -> 2;
            case 0x11, 0x13, 0x14, 0x84,
                 0x99, 0x9a, 0x9b, 0x9c, 0x9d, 0x9e, 0x9f, 0xa0, 0xa1, 0xa2, 0xa3, 0xa4, 0xa5, 0xa6, 0xa7, 0xa8,
                 0xb2, 0xb3, 0xb4, 0xb5, 0xb6, 0xb7, 0xb8, 0xbb, 0xbd, 0xc0, 0xc1, 0xc6, 0xc7 -> 3;
            case 0xc5 -> 4;
            case 0xb9, 0xba, 0xc8, 0xc9 -> 5;
            default -> 1;
        };
    }

    private static String decodeModifiedUtf8(byte[] data, int offset, int length) {
        char[] chars = new char[length];
        int ci = 0;
        int i = offset;
        int end = offset + length;
        while (i < end) {
            int c = data[i++] & 0xFF;
            if ((c & 0x80) == 0) {
                chars[ci++] = (char) c;
            } else if ((c & 0xE0) == 0xC0) {
                int c2 = data[i++] & 0xFF;
                chars[ci++] = (char) (((c & 0x1F) << 6) | (c2 & 0x3F));
            } else {
                int c2 = data[i++] & 0xFF;
                int c3 = data[i++] & 0xFF;
                chars[ci++] = (char) (((c & 0x0F) << 12) | ((c2 & 0x3F) << 6) | (c3 & 0x3F));
            }
        }
        return new String(chars, 0, ci);
    }
}
