package ssms.controller.reflection.compiler;

import ssms.controller.reflection.ClassReflector;
import ssms.controller.reflection.ConstructorReflector;
import ssms.controller.reflection.FieldReflector;
import ssms.controller.reflection.MethodReflector;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Compiles reflection bindings into real JVM {@code .class} implementations on first load
 * via {@link MethodHandles.Lookup#defineClass(byte[])}.
 *
 * <p>Strategy per member:
 * <ul>
 *   <li><b>Public method / constructor / field on a public class</b>: compiled directly to
 *       JVM bytecode ({@code invokevirtual}, {@code invokestatic}, {@code new}/{@code invokespecial},
 *       {@code getfield}/{@code putfield}/{@code getstatic}/{@code putstatic}). Zero reflection
 *       remains after compilation!</li>
 *   <li><b>Private or protected field / method</b>: resolved once via {@code unreflect*},
 *       adapted with {@code asType} to the exact interface signature, stored in a
 *       {@code private static final MethodHandle} field on the generated class, and invoked
 *       via {@code invokeExact}. HotSpot C2 compiles {@code static final MethodHandle.invokeExact}
 *       into a direct inlined load/store or call with zero boxing and zero per-call access checks.</li>
 * </ul>
 * </p>
 *
 * <p>All bindings on an interface are validated eagerly at compile time: if any Starsector
 * class/method/field changed, {@link #compile(MethodHandles.Lookup)} throws a single
 * {@link BridgeCompilationException} listing every broken binding instead of failing lazily
 * mid-gameplay.</p>
 */
public final class BridgeCompiler<T> {

    private static final int ACC_PUBLIC   = 0x0001;
    private static final int ACC_STATIC   = 0x0008;
    private static final int ACC_FINAL    = 0x0010;
    private static final int ACC_ABSTRACT = 0x0400;

    private static boolean isPublic(int mods) { return (mods & ACC_PUBLIC) != 0; }
    private static boolean isStatic(int mods) { return (mods & ACC_STATIC) != 0; }
    private static boolean isFinal(int mods)  { return (mods & ACC_FINAL)  != 0; }

    private static final AtomicInteger CLASS_SEQ = new AtomicInteger(1);
    private static final Map<Integer, MethodHandle[]> PENDING_HANDLES = new ConcurrentHashMap<>();

    // Bridge into MethodHandles.Lookup.unreflect / unreflectGetter / unreflectSetter without
    // referencing java.lang.reflect.Field/Method directly in bytecode (ScriptClassLoader compliance).
    private static final MethodHandle MH_UNREFLECT;
    private static final MethodHandle MH_UNREFLECT_CTOR;
    private static final MethodHandle MH_UNREFLECT_GETTER;
    private static final MethodHandle MH_UNREFLECT_SETTER;
    private static final MethodHandle MH_FIELD_GET_MODIFIERS;
    private static final MethodHandle MH_FIELD_SET_ACCESSIBLE;
    private static final MethodHandle MH_CTOR_GET_MODIFIERS;
    private static final MethodHandle MH_CTOR_SET_ACCESSIBLE;
    private static final MethodHandle MH_METHOD_GET_DECLARING_CLASS;
    private static final MethodHandle MH_FIELD_GET_DECLARING_CLASS;

    static {
        try {
            ClassLoader boot = Class.class.getClassLoader();
            Class<?> fieldClass = Class.forName("java.lang.reflect.Field", false, boot);
            Class<?> methodClass = Class.forName("java.lang.reflect.Method", false, boot);
            Class<?> ctorClass = Class.forName("java.lang.reflect.Constructor", false, boot);
            MethodHandles.Lookup lookup = MethodHandles.lookup();

            MH_UNREFLECT = lookup.findVirtual(MethodHandles.Lookup.class, "unreflect",
                    MethodType.methodType(MethodHandle.class, methodClass));
            MH_UNREFLECT_CTOR = lookup.findVirtual(MethodHandles.Lookup.class, "unreflectConstructor",
                    MethodType.methodType(MethodHandle.class, ctorClass));
            MH_UNREFLECT_GETTER = lookup.findVirtual(MethodHandles.Lookup.class, "unreflectGetter",
                    MethodType.methodType(MethodHandle.class, fieldClass));
            MH_UNREFLECT_SETTER = lookup.findVirtual(MethodHandles.Lookup.class, "unreflectSetter",
                    MethodType.methodType(MethodHandle.class, fieldClass));
            MH_FIELD_GET_MODIFIERS = lookup.findVirtual(fieldClass, "getModifiers",
                    MethodType.methodType(int.class));
            MH_FIELD_SET_ACCESSIBLE = lookup.findVirtual(fieldClass, "setAccessible",
                    MethodType.methodType(void.class, boolean.class));
            MH_CTOR_GET_MODIFIERS = lookup.findVirtual(ctorClass, "getModifiers",
                    MethodType.methodType(int.class));
            MH_CTOR_SET_ACCESSIBLE = lookup.findVirtual(ctorClass, "setAccessible",
                    MethodType.methodType(void.class, boolean.class));
            MH_METHOD_GET_DECLARING_CLASS = lookup.findVirtual(methodClass, "getDeclaringClass",
                    MethodType.methodType(Class.class));
            MH_FIELD_GET_DECLARING_CLASS = lookup.findVirtual(fieldClass, "getDeclaringClass",
                    MethodType.methodType(Class.class));
        } catch (Throwable ex) {
            throw new RuntimeException("Failed to initialize BridgeCompiler meta-handles", ex);
        }
    }

    public static final class BridgeCompilationException extends RuntimeException {
        public final List<String> errors;

        public BridgeCompilationException(Class<?> iface, List<String> errors) {
            super("Failed to compile bridge " + iface.getName() + ":\n  - " + String.join("\n  - ", errors));
            this.errors = Collections.unmodifiableList(new ArrayList<>(errors));
        }
    }

    public static final class CompilationStats {
        public final int directBytecodeBindings;
        public final int staticFinalHandleBindings;
        public final int emittedClassBytes;

        CompilationStats(int directBytecodeBindings, int staticFinalHandleBindings, int emittedClassBytes) {
            this.directBytecodeBindings = directBytecodeBindings;
            this.staticFinalHandleBindings = staticFinalHandleBindings;
            this.emittedClassBytes = emittedClassBytes;
        }

        @Override
        public String toString() {
            return "direct=" + directBytecodeBindings
                    + ", staticFinalHandle=" + staticFinalHandleBindings
                    + ", classBytes=" + emittedClassBytes;
        }
    }

    private final Class<T> iface;
    private final Map<String, MethodReflector> ifaceMethods = new LinkedHashMap<>();
    private final List<BridgeClassEmitter.MethodBinding> bindings = new ArrayList<>();
    private final List<MethodHandle> handles = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final Set<String> boundIfaceMethods = new HashSet<>();
    private int directCount = 0;
    private int handleCount = 0;
    private byte[] lastEmittedBytes;
    private CompilationStats lastStats;

    private BridgeCompiler(Class<T> iface) {
        if (!iface.isInterface()) {
            throw new IllegalArgumentException(iface.getName() + " must be an interface");
        }
        this.iface = iface;
        for (MethodReflector m : new ClassReflector(iface).getDeclaredMethods()) {
            if ((m.getModifiers() & ACC_ABSTRACT) != 0) {
                ifaceMethods.put(m.getName(), m);
            }
        }
    }

    public static <T> BridgeCompiler<T> forInterface(Class<T> iface) {
        return new BridgeCompiler<>(iface);
    }

    /**
     * Called once by generated {@code <clinit>} to claim its {@code MethodHandle[]} array
     * and immediately release the reference from {@link #PENDING_HANDLES}.
     */
    public static MethodHandle[] claimHandles(int batchId) {
        MethodHandle[] arr = PENDING_HANDLES.remove(batchId);
        if (arr == null) {
            throw new IllegalStateException("No pending MethodHandle batch for id=" + batchId);
        }
        return arr;
    }

    public byte[] getLastEmittedBytes() {
        return lastEmittedBytes;
    }

    public CompilationStats getLastStats() {
        return lastStats;
    }

    /**
     * Binds an interface method to an instance method on {@code targetClass}.
     * Uses direct {@code invokevirtual}/{@code invokeinterface} if public on a public class,
     * otherwise falls back to {@code static final MethodHandle.invokeExact}.
     */
    public BridgeCompiler<T> bindMethod(String ifaceMethodName, Class<?> targetClass, String targetMethodName) {
        MethodReflector ifaceM = requireIfaceMethod(ifaceMethodName);
        if (ifaceM == null) return this;
        if (targetClass == null) {
            errors.add(ifaceMethodName + ": targetClass is null");
            return this;
        }
        MethodReflector targetM = findMethodMatchingArity(targetClass, targetMethodName, ifaceM.getParameterTypes().length - 1, false);
        if (targetM == null) {
            errors.add(ifaceMethodName + ": could not find instance method " + targetClass.getName() + "." + targetMethodName);
            return this;
        }
        return bindResolvedMethod(ifaceMethodName, ifaceM, targetClass, targetM, false);
    }

    /**
     * Binds an interface method to an instance method on {@code targetClass} matching exact parameter types.
     */
    public BridgeCompiler<T> bindMethod(String ifaceMethodName, Class<?> targetClass, String targetMethodName, Class<?>... targetParamTypes) {
        MethodReflector ifaceM = requireIfaceMethod(ifaceMethodName);
        if (ifaceM == null) return this;
        if (targetClass == null) {
            errors.add(ifaceMethodName + ": targetClass is null");
            return this;
        }
        MethodReflector targetM = findExactMethod(targetClass, targetMethodName, targetParamTypes);
        if (targetM == null) {
            errors.add(ifaceMethodName + ": could not find method " + targetClass.getName() + "." + targetMethodName + Arrays.toString(targetParamTypes));
            return this;
        }
        return bindResolvedMethod(ifaceMethodName, ifaceM, targetClass, targetM, isStatic(targetM.getModifiers()));
    }

    /**
     * Binds an interface method to an already-discovered instance method ({@link MethodReflector}),
     * e.g. an obfuscated method discovered by signature.
     */
    public BridgeCompiler<T> bindInstanceMethod(String ifaceMethodName, Class<?> targetClass, MethodReflector targetM) {
        MethodReflector ifaceM = requireIfaceMethod(ifaceMethodName);
        if (ifaceM == null) return this;
        if (targetClass == null || targetM == null) {
            errors.add(ifaceMethodName + ": null targetClass or MethodReflector");
            return this;
        }
        return bindResolvedMethod(ifaceMethodName, ifaceM, targetClass, targetM, false);
    }

    /**
     * Binds an interface method to a static method on {@code targetClass} (or an already-discovered {@link MethodReflector}).
     */
    public BridgeCompiler<T> bindStaticMethod(String ifaceMethodName, Class<?> targetClass, MethodReflector targetM) {
        MethodReflector ifaceM = requireIfaceMethod(ifaceMethodName);
        if (ifaceM == null) return this;
        if (targetClass == null || targetM == null) {
            errors.add(ifaceMethodName + ": null targetClass or MethodReflector");
            return this;
        }
        return bindResolvedMethod(ifaceMethodName, ifaceM, targetClass, targetM, true);
    }

    /**
     * Binds an interface method to a constructor on {@code targetClass}.
     */
    public BridgeCompiler<T> bindConstructor(String ifaceMethodName, Class<?> targetClass, Class<?>... paramTypes) {
        MethodReflector ifaceM = requireIfaceMethod(ifaceMethodName);
        if (ifaceM == null) return this;
        if (targetClass == null) {
            errors.add(ifaceMethodName + ": targetClass is null");
            return this;
        }
        ConstructorReflector ctor = new ClassReflector(targetClass).getDeclaredConstructor(paramTypes);
        if (ctor == null) {
            errors.add(ifaceMethodName + ": missing constructor " + targetClass.getName() + Arrays.toString(paramTypes));
            return this;
        }
        try {
            Object rawCtor = extractRaw(ctor, "ctor");
            int mods = (int) MH_CTOR_GET_MODIFIERS.invoke(rawCtor);
            if (isPublic(targetClass.getModifiers()) && isPublic(mods)) {
                bindings.add(BridgeClassEmitter.MethodBinding.directMethod(
                        ifaceMethodName, ifaceM.getParameterTypes(), ifaceM.getReturnType(),
                        BridgeClassEmitter.BindingKind.DIRECT_CONSTRUCTOR,
                        BridgeClassEmitter.internalName(targetClass), "<init>",
                        paramTypes, targetClass));
                directCount++;
                boundIfaceMethods.add(ifaceMethodName);
                return this;
            }
            MH_CTOR_SET_ACCESSIBLE.invoke(rawCtor, true);
            MethodHandle mh = (MethodHandle) MH_UNREFLECT_CTOR.invoke(MethodHandles.lookup(), rawCtor);
            MethodType exactType = MethodType.methodType(ifaceM.getReturnType(), ifaceM.getParameterTypes());
            int idx = handles.size();
            handles.add(mh.asType(exactType));
            bindings.add(BridgeClassEmitter.MethodBinding.handleInvokeExact(
                    ifaceMethodName, ifaceM.getParameterTypes(), ifaceM.getReturnType(),
                    idx, exactType.toMethodDescriptorString()));
            handleCount++;
            boundIfaceMethods.add(ifaceMethodName);
        } catch (Throwable ex) {
            errors.add(ifaceMethodName + ": failed to bind constructor: " + ex);
        }
        return this;
    }

    /**
     * Binds an interface method to read a field (instance or static) on {@code targetClass}.
     * Uses direct {@code getfield}/{@code getstatic} if public, or {@code static final MethodHandle.invokeExact} if private/protected.
     */
    public BridgeCompiler<T> bindFieldGetter(String ifaceMethodName, Class<?> targetClass, String fieldName) {
        MethodReflector ifaceM = requireIfaceMethod(ifaceMethodName);
        if (ifaceM == null) return this;
        FieldReflector f = findFieldInHierarchy(targetClass, fieldName);
        if (f == null) {
            errors.add(ifaceMethodName + ": missing field " + (targetClass != null ? targetClass.getName() : "null") + "." + fieldName);
            return this;
        }
        return bindResolvedField(ifaceMethodName, ifaceM, targetClass, f, true);
    }

    /**
     * Binds an interface method to write a field (instance or static) on {@code targetClass}.
     * Uses direct {@code putfield}/{@code putstatic} if public, or {@code static final MethodHandle.invokeExact} if private/protected.
     */
    public BridgeCompiler<T> bindFieldSetter(String ifaceMethodName, Class<?> targetClass, String fieldName) {
        MethodReflector ifaceM = requireIfaceMethod(ifaceMethodName);
        if (ifaceM == null) return this;
        FieldReflector f = findFieldInHierarchy(targetClass, fieldName);
        if (f == null) {
            errors.add(ifaceMethodName + ": missing field " + (targetClass != null ? targetClass.getName() : "null") + "." + fieldName);
            return this;
        }
        return bindResolvedField(ifaceMethodName, ifaceM, targetClass, f, false);
    }

    /**
     * Validates all bindings, emits a JVM {@code .class} file in memory, loads it via
     * {@link MethodHandles.Lookup#defineClass(byte[])}, and returns the compiled bridge instance.
     */
    @SuppressWarnings("unchecked")
    public T compile(MethodHandles.Lookup lookup) {
        for (String name : ifaceMethods.keySet()) {
            if (!boundIfaceMethods.contains(name)) {
                errors.add("Unbound interface method: " + iface.getSimpleName() + "." + name);
            }
        }
        if (!errors.isEmpty()) {
            throw new BridgeCompilationException(iface, errors);
        }

        String pkg = lookup.lookupClass().getPackageName().replace('.', '/');
        String simpleName = iface.getSimpleName() + "$Gen_" + CLASS_SEQ.getAndIncrement();
        String genInternal = pkg.isEmpty() ? simpleName : (pkg + "/" + simpleName);
        int batchId = handles.isEmpty() ? -1 : CLASS_SEQ.getAndIncrement();
        if (!handles.isEmpty()) {
            PENDING_HANDLES.put(batchId, handles.toArray(new MethodHandle[0]));
        }

        byte[] classBytes = BridgeClassEmitter.emit(genInternal, iface, bindings, handles.size(), batchId);
        this.lastEmittedBytes = classBytes;
        this.lastStats = new CompilationStats(directCount, handleCount, classBytes.length);

        try {
            Class<?> genCls = lookup.defineClass(classBytes);
            MethodHandle ctor = lookup.findConstructor(genCls, MethodType.methodType(void.class));
            return (T) ctor.invoke();
        } catch (Throwable ex) {
            PENDING_HANDLES.remove(batchId);
            throw new RuntimeException("Failed to define or instantiate compiled bridge for " + iface.getName(), ex);
        }
    }

    private BridgeCompiler<T> bindResolvedMethod(
            String ifaceMethodName, MethodReflector ifaceM,
            Class<?> targetClass, MethodReflector targetM, boolean isStatic) {
        int mods = targetM.getModifiers();
        boolean publiclyAccessible = isPublic(targetClass.getModifiers()) && isPublic(mods);
        Class<?>[] ifaceParams = ifaceM.getParameterTypes();
        Class<?> ifaceRet = ifaceM.getReturnType();

        if (publiclyAccessible) {
            BridgeClassEmitter.BindingKind kind;
            if (isStatic) {
                kind = BridgeClassEmitter.BindingKind.DIRECT_STATIC;
            } else if (targetClass.isInterface()) {
                kind = BridgeClassEmitter.BindingKind.DIRECT_INTERFACE;
            } else {
                kind = BridgeClassEmitter.BindingKind.DIRECT_VIRTUAL;
            }
            bindings.add(BridgeClassEmitter.MethodBinding.directMethod(
                    ifaceMethodName, ifaceParams, ifaceRet, kind,
                    BridgeClassEmitter.internalName(targetClass), targetM.getName(),
                    targetM.getParameterTypes(), targetM.getReturnType()));
            directCount++;
            boundIfaceMethods.add(ifaceMethodName);
            return this;
        }

        // Private or protected method -> compile into private static final MethodHandle + invokeExact
        try {
            targetM.setAccessible(true);
            Object rawMethod = extractRaw(targetM, "methodObj");
            MethodHandle mh = (MethodHandle) MH_UNREFLECT.invoke(MethodHandles.lookup(), rawMethod);
            MethodType exactType = MethodType.methodType(ifaceRet, ifaceParams);
            MethodHandle adapted = mh.asType(exactType);
            int idx = handles.size();
            handles.add(adapted);
            bindings.add(BridgeClassEmitter.MethodBinding.handleInvokeExact(
                    ifaceMethodName, ifaceParams, ifaceRet, idx, exactType.toMethodDescriptorString()));
            handleCount++;
            boundIfaceMethods.add(ifaceMethodName);
        } catch (Throwable ex) {
            errors.add(ifaceMethodName + ": failed to unreflect method " + targetClass.getName() + "." + targetM.getName() + ": " + ex);
        }
        return this;
    }

    private BridgeCompiler<T> bindResolvedField(
            String ifaceMethodName, MethodReflector ifaceM,
            Class<?> targetClass, FieldReflector field, boolean isGetter) {
        try {
            Object rawField = extractRaw(field, "fieldObj");
            int mods = (int) MH_FIELD_GET_MODIFIERS.invoke(rawField);
            Class<?> declClass = (Class<?>) MH_FIELD_GET_DECLARING_CLASS.invoke(rawField);
            boolean isStatic = isStatic(mods);
            boolean publiclyAccessible = isPublic(declClass.getModifiers()) && isPublic(mods);
            Class<?>[] ifaceParams = ifaceM.getParameterTypes();
            Class<?> ifaceRet = ifaceM.getReturnType();

            if (publiclyAccessible && (isGetter || !isFinal(mods))) {
                BridgeClassEmitter.BindingKind kind;
                if (isGetter) {
                    kind = isStatic ? BridgeClassEmitter.BindingKind.DIRECT_GETSTATIC : BridgeClassEmitter.BindingKind.DIRECT_GETFIELD;
                } else {
                    kind = isStatic ? BridgeClassEmitter.BindingKind.DIRECT_PUTSTATIC : BridgeClassEmitter.BindingKind.DIRECT_PUTFIELD;
                }
                bindings.add(BridgeClassEmitter.MethodBinding.directField(
                        ifaceMethodName, ifaceParams, ifaceRet, kind,
                        BridgeClassEmitter.internalName(declClass), field.getName(), field.getType()));
                directCount++;
                boundIfaceMethods.add(ifaceMethodName);
                return this;
            }

            // Private/protected field -> static final MethodHandle + invokeExact (JIT-inlined, zero boxing)
            MH_FIELD_SET_ACCESSIBLE.invoke(rawField, true);
            MethodHandle mh = isGetter
                    ? (MethodHandle) MH_UNREFLECT_GETTER.invoke(MethodHandles.lookup(), rawField)
                    : (MethodHandle) MH_UNREFLECT_SETTER.invoke(MethodHandles.lookup(), rawField);
            MethodType exactType = MethodType.methodType(ifaceRet, ifaceParams);
            MethodHandle adapted = mh.asType(exactType);
            int idx = handles.size();
            handles.add(adapted);
            bindings.add(BridgeClassEmitter.MethodBinding.handleInvokeExact(
                    ifaceMethodName, ifaceParams, ifaceRet, idx, exactType.toMethodDescriptorString()));
            handleCount++;
            boundIfaceMethods.add(ifaceMethodName);
        } catch (Throwable ex) {
            errors.add(ifaceMethodName + ": failed to bind field " + field.getName() + ": " + ex);
        }
        return this;
    }

    private MethodReflector requireIfaceMethod(String name) {
        MethodReflector m = ifaceMethods.get(name);
        if (m == null) {
            errors.add("Interface " + iface.getSimpleName() + " has no abstract method named '" + name + "'");
        }
        return m;
    }

    private static MethodReflector findExactMethod(Class<?> cls, String name, Class<?>[] paramTypes) {
        boolean prev = ClassReflector.suppressWarnings;
        ClassReflector.suppressWarnings = true;
        try {
            for (Class<?> cur = cls; cur != null; cur = cur.getSuperclass()) {
                MethodReflector m = new ClassReflector(cur).getDeclaredMethod(name, paramTypes);
                if (m != null) return m;
            }
            if (cls.isInterface()) {
                for (Class<?> iface : cls.getInterfaces()) {
                    MethodReflector m = findExactMethod(iface, name, paramTypes);
                    if (m != null) return m;
                }
            }
            return null;
        } finally {
            ClassReflector.suppressWarnings = prev;
        }
    }

    private static MethodReflector findMethodMatchingArity(Class<?> cls, String name, int arity, boolean wantStatic) {
        for (Class<?> cur = cls; cur != null; cur = cur.getSuperclass()) {
            MethodReflector best = null;
            for (MethodReflector m : new ClassReflector(cur).getDeclaredMethods()) {
                if (!name.equals(m.getName())) continue;
                if (isStatic(m.getModifiers()) != wantStatic) continue;
                if (m.getParameterTypes().length != arity) continue;
                // Prefer non-bridge / non-synthetic overload when covariant bridge methods exist
                boolean synthetic = (m.getModifiers() & 0x1000) != 0;
                if (best == null || !synthetic) {
                    best = m;
                    if (!synthetic) break;
                }
            }
            if (best != null) return best;
        }
        if (cls.isInterface()) {
            for (Class<?> iface : cls.getInterfaces()) {
                MethodReflector m = findMethodMatchingArity(iface, name, arity, wantStatic);
                if (m != null) return m;
            }
        }
        return null;
    }

    private static FieldReflector findFieldInHierarchy(Class<?> cls, String name) {
        boolean prev = ClassReflector.suppressWarnings;
        ClassReflector.suppressWarnings = true;
        try {
            for (Class<?> cur = cls; cur != null; cur = cur.getSuperclass()) {
                FieldReflector f = new ClassReflector(cur).getDeclaredField(name);
                if (f != null) return f;
            }
            return null;
        } finally {
            ClassReflector.suppressWarnings = prev;
        }
    }

    private static Object extractRaw(Object wrapper, String fieldName) {
        FieldReflector f = new ClassReflector(wrapper.getClass()).getDeclaredField(fieldName);
        return f.get(wrapper);
    }
}
