package shipmastery.util;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public final class ReflectionBridge {
    private static final MethodHandles.Lookup LOOKUP = MethodHandles.lookup();
    private static final Class<?> FIELD_CLASS = loadReflectionClass("java.lang.reflect.Field");
    private static final Class<?> METHOD_CLASS = loadReflectionClass("java.lang.reflect.Method");
    private static final Class<?> CONSTRUCTOR_CLASS = loadReflectionClass("java.lang.reflect.Constructor");
    private static final Class<?> EXECUTABLE_CLASS = loadReflectionClass("java.lang.reflect.Executable");
    private static final Class<?> ACCESSIBLE_OBJECT_CLASS = loadReflectionClass("java.lang.reflect.AccessibleObject");
    private static final Class<?> INVOCATION_HANDLER_CLASS = loadReflectionClass("java.lang.reflect.InvocationHandler");
    private static final Class<?> ARRAY_CLASS = loadReflectionClass("java.lang.reflect.Array");
    private static final Class<?> PROXY_CLASS = loadReflectionClass("java.lang.reflect.Proxy");

    private static final MethodHandle ARRAY_NEW_INSTANCE;
    private static final MethodHandle ARRAY_SET;
    private static final MethodHandle GET_DECLARED_FIELD;
    private static final MethodHandle GET_METHOD;
    private static final MethodHandle GET_DECLARED_METHOD;
    private static final MethodHandle GET_DECLARED_CONSTRUCTOR;
    private static final MethodHandle GET_DECLARED_FIELDS;
    private static final MethodHandle GET_DECLARED_METHODS;
    private static final MethodHandle GET_METHODS;
    private static final MethodHandle GET_DECLARED_CONSTRUCTORS;
    private static final MethodHandle GET_CONSTRUCTORS;
    private static final MethodHandle SET_ACCESSIBLE;
    private static final MethodHandle FIELD_GET;
    private static final MethodHandle FIELD_SET;
    private static final MethodHandle FIELD_GET_NAME;
    private static final MethodHandle FIELD_GET_TYPE;
    private static final MethodHandle METHOD_INVOKE;
    private static final MethodHandle METHOD_GET_NAME;
    private static final MethodHandle METHOD_GET_PARAMETER_COUNT;
    private static final MethodHandle METHOD_GET_PARAMETER_TYPES;
    private static final MethodHandle METHOD_GET_RETURN_TYPE;
    private static final MethodHandle CONSTRUCTOR_NEW_INSTANCE;
    private static final MethodHandle LOOKUP_UNREFLECT;
    private static final MethodHandle AS_INTERFACE_INSTANCE;
    private static final MethodHandle NEW_PROXY_INSTANCE;
    private static final MethodHandle IS_PROXY_CLASS;

    static {
        try {
            ARRAY_NEW_INSTANCE = findStatic(ARRAY_CLASS, "newInstance", Object.class, Class.class, int.class);
            ARRAY_SET = findStatic(ARRAY_CLASS, "set", void.class, Object.class, int.class, Object.class);

            Class<?> fieldArrayClass = arrayClass(FIELD_CLASS);
            Class<?> methodArrayClass = arrayClass(METHOD_CLASS);
            Class<?> constructorArrayClass = arrayClass(CONSTRUCTOR_CLASS);

            GET_DECLARED_FIELD = findVirtual(Class.class, "getDeclaredField", FIELD_CLASS, String.class);
            GET_METHOD = findVirtual(Class.class, "getMethod", METHOD_CLASS, String.class, Class[].class);
            GET_DECLARED_METHOD = findVirtual(Class.class, "getDeclaredMethod", METHOD_CLASS, String.class, Class[].class);
            GET_DECLARED_CONSTRUCTOR = findVirtual(Class.class, "getDeclaredConstructor", CONSTRUCTOR_CLASS, Class[].class);
            GET_DECLARED_FIELDS = findVirtual(Class.class, "getDeclaredFields", fieldArrayClass);
            GET_DECLARED_METHODS = findVirtual(Class.class, "getDeclaredMethods", methodArrayClass);
            GET_METHODS = findVirtual(Class.class, "getMethods", methodArrayClass);
            GET_DECLARED_CONSTRUCTORS = findVirtual(Class.class, "getDeclaredConstructors", constructorArrayClass);
            GET_CONSTRUCTORS = findVirtual(Class.class, "getConstructors", constructorArrayClass);
            SET_ACCESSIBLE = findVirtual(ACCESSIBLE_OBJECT_CLASS, "setAccessible", void.class, boolean.class);
            FIELD_GET = findVirtual(FIELD_CLASS, "get", Object.class, Object.class);
            FIELD_SET = findVirtual(FIELD_CLASS, "set", void.class, Object.class, Object.class);
            FIELD_GET_NAME = findVirtual(FIELD_CLASS, "getName", String.class);
            FIELD_GET_TYPE = findVirtual(FIELD_CLASS, "getType", Class.class);
            METHOD_INVOKE = findVirtual(METHOD_CLASS, "invoke", Object.class, Object.class, Object[].class);
            METHOD_GET_NAME = findVirtual(METHOD_CLASS, "getName", String.class);
            METHOD_GET_PARAMETER_COUNT = findVirtual(EXECUTABLE_CLASS, "getParameterCount", int.class);
            METHOD_GET_PARAMETER_TYPES = findVirtual(EXECUTABLE_CLASS, "getParameterTypes", Class[].class);
            METHOD_GET_RETURN_TYPE = findVirtual(METHOD_CLASS, "getReturnType", Class.class);
            CONSTRUCTOR_NEW_INSTANCE = findVirtual(CONSTRUCTOR_CLASS, "newInstance", Object.class, Object[].class);
            LOOKUP_UNREFLECT = findVirtual(MethodHandles.Lookup.class, "unreflect", MethodHandle.class, METHOD_CLASS);
            AS_INTERFACE_INSTANCE = findStatic(MethodHandleProxies.class, "asInterfaceInstance",
                    Object.class, Class.class, MethodHandle.class);
            NEW_PROXY_INSTANCE = findStatic(PROXY_CLASS, "newProxyInstance", Object.class,
                    ClassLoader.class, Class[].class, INVOCATION_HANDLER_CLASS);
            IS_PROXY_CLASS = findStatic(PROXY_CLASS, "isProxyClass", boolean.class, Class.class);
        } catch (Throwable t) {
            throw new ExceptionInInitializerError(t);
        }
    }

    private ReflectionBridge() {
    }

    public static Object getField(Object target, String name) {
        if (target == null) throw new IllegalArgumentException("Target must not be null");
        return getField(target.getClass(), target, name);
    }

    public static Object getDeclaredField(Class<?> owner, String name) {
        try {
            Object field = invokeHandle(GET_DECLARED_FIELD, owner, name);
            invokeHandle(SET_ACCESSIBLE, field, true);
            return field;
        } catch (Throwable t) {
            throw failure(t);
        }
    }

    public static Object getStaticField(Class<?> owner, String name) {
        return getField(owner, null, name);
    }

    public static void setField(Object target, String name, Object value) {
        if (target == null) throw new IllegalArgumentException("Target must not be null");
        setField(target.getClass(), target, name, value);
    }

    public static void setStaticField(Class<?> owner, String name, Object value) {
        setField(owner, null, name, value);
    }

    public static Object invoke(Object target, String name, Class<?>[] parameterTypes, Object... arguments) {
        if (target == null) throw new IllegalArgumentException("Target must not be null");
        return invoke(target.getClass(), target, name, parameterTypes, arguments);
    }

    public static Object invokePublic(Object target, String name, Class<?>[] parameterTypes, Object... arguments) {
        if (target == null) throw new IllegalArgumentException("Target must not be null");
        return invokeMember(getPublicMethod(target.getClass(), name, parameterTypes), target, arguments);
    }

    public static Object invokeStatic(Class<?> owner, String name, Class<?>[] parameterTypes, Object... arguments) {
        return invoke(owner, null, name, parameterTypes, arguments);
    }

    public static Object newInstance(Class<?> type, Class<?>[] parameterTypes, Object... arguments) {
        try {
            Object constructor = findConstructor(type, parameterTypes);
            return invokeHandle(CONSTRUCTOR_NEW_INSTANCE, constructor, normalizedArguments(arguments));
        } catch (Throwable t) {
            throw failure(t);
        }
    }

    public static Object[] getDeclaredFields(Class<?> type) {
        return getMembers(GET_DECLARED_FIELDS, type);
    }

    public static Object[] getDeclaredMethods(Class<?> type) {
        return getMembers(GET_DECLARED_METHODS, type);
    }

    public static Object[] getMethods(Class<?> type) {
        return getMembers(GET_METHODS, type);
    }

    public static Object[] getDeclaredConstructors(Class<?> type) {
        return getMembers(GET_DECLARED_CONSTRUCTORS, type);
    }

    public static Object[] getConstructors(Class<?> type) {
        return getMembers(GET_CONSTRUCTORS, type);
    }

    public static String getFieldName(Object field) {
        return (String) invokeHandleUnchecked(FIELD_GET_NAME, field);
    }

    public static Class<?> getFieldType(Object field) {
        return (Class<?>) invokeHandleUnchecked(FIELD_GET_TYPE, field);
    }

    public static String getMethodName(Object method) {
        return (String) invokeHandleUnchecked(METHOD_GET_NAME, method);
    }

    public static int getParameterCount(Object executable) {
        return (int) invokeHandleUnchecked(METHOD_GET_PARAMETER_COUNT, executable);
    }

    public static Class<?>[] getParameterTypes(Object executable) {
        return (Class<?>[]) invokeHandleUnchecked(METHOD_GET_PARAMETER_TYPES, executable);
    }

    public static Class<?> getReturnType(Object method) {
        return (Class<?>) invokeHandleUnchecked(METHOD_GET_RETURN_TYPE, method);
    }

    public static Object getFieldValue(Object field, Object target) {
        return invokeHandleUnchecked(FIELD_GET, field, target);
    }

    public static void setFieldValue(Object field, Object target, Object value) {
        invokeHandleUnchecked(FIELD_SET, field, target, value);
    }

    public static Object invokeMember(Object method, Object target, Object... arguments) {
        return invokeHandleUnchecked(METHOD_INVOKE, method, target, normalizedArguments(arguments));
    }

    public static Object newInstance(Object constructor, Object... arguments) {
        return invokeHandleUnchecked(CONSTRUCTOR_NEW_INSTANCE, constructor, normalizedArguments(arguments));
    }

    public static Object newArray(Class<?> componentType, int length) {
        return invokeHandleUnchecked(ARRAY_NEW_INSTANCE, componentType, length);
    }

    public static void setArrayElement(Object array, int index, Object value) {
        invokeHandleUnchecked(ARRAY_SET, array, index, value);
    }

    public static boolean isProxyClass(Class<?> type) {
        return (boolean) invokeHandleUnchecked(IS_PROXY_CLASS, type);
    }

    public static Object getPublicMethod(Class<?> type, String name, Class<?>... parameterTypes) {
        try {
            return invokeHandle(GET_METHOD, type, name, parameterTypes == null ? new Class<?>[0] : parameterTypes);
        } catch (Throwable t) {
            throw failure(t);
        }
    }

    public static void setAccessible(Object member, boolean accessible) {
        invokeHandleUnchecked(SET_ACCESSIBLE, member, accessible);
    }

    public static MethodHandle unreflect(Object method) {
        return (MethodHandle) invokeHandleUnchecked(LOOKUP_UNREFLECT, LOOKUP, method);
    }

    public static Object createProxy(Class<?> interfaceType, MethodHandle invocationHandler) {
        return createProxy(interfaceType.getClassLoader(), new Class<?>[]{interfaceType}, invocationHandler);
    }

    public static Object createProxy(ClassLoader loader, Class<?>[] interfaces, MethodHandle invocationHandler) {
        try {
            MethodType handlerType = MethodType.methodType(Object.class, Object.class, METHOD_CLASS, Object[].class);
            MethodHandle adaptedHandler = invocationHandler.asType(handlerType);
            Object handler = invokeHandle(AS_INTERFACE_INSTANCE, INVOCATION_HANDLER_CLASS, adaptedHandler);
            return invokeHandle(NEW_PROXY_INSTANCE, loader, interfaces, handler);
        } catch (Throwable t) {
            throw failure(t);
        }
    }

    public static Object getField(Class<?> owner, Object target, String name) {
        try {
            return invokeHandle(FIELD_GET, findField(owner, name), target);
        } catch (Throwable t) {
            throw failure(t);
        }
    }

    private static void setField(Class<?> owner, Object target, String name, Object value) {
        try {
            invokeHandle(FIELD_SET, findField(owner, name), target, value);
        } catch (Throwable t) {
            throw failure(t);
        }
    }

    private static Object invoke(Class<?> owner, Object target, String name, Class<?>[] parameterTypes, Object... arguments) {
        try {
            return invokeHandle(METHOD_INVOKE, findMethod(owner, name, parameterTypes), target,
                    normalizedArguments(arguments));
        } catch (Throwable t) {
            throw failure(t);
        }
    }

    private static Object[] getMembers(MethodHandle getter, Class<?> type) {
        try {
            return (Object[]) invokeHandle(getter, type);
        } catch (Throwable t) {
            throw failure(t);
        }
    }

    private static Object findField(Class<?> type, String name) throws Throwable {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Object field = invokeHandle(GET_DECLARED_FIELD, current, name);
                invokeHandle(SET_ACCESSIBLE, field, true);
                return field;
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(type.getName() + "." + name);
    }

    private static Object findMethod(Class<?> type, String name, Class<?>[] parameterTypes) throws Throwable {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Object method = invokeHandle(GET_DECLARED_METHOD, current, name,
                        parameterTypes == null ? new Class<?>[0] : parameterTypes);
                invokeHandle(SET_ACCESSIBLE, method, true);
                return method;
            } catch (NoSuchMethodException ignored) {
            }
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    private static Object findConstructor(Class<?> type, Class<?>[] parameterTypes) throws Throwable {
        Object constructor = invokeHandle(GET_DECLARED_CONSTRUCTOR, type,
                parameterTypes == null ? new Class<?>[0] : parameterTypes);
        invokeHandle(SET_ACCESSIBLE, constructor, true);
        return constructor;
    }

    private static Class<?> arrayClass(Class<?> componentType) throws Throwable {
        Object array = invokeHandle(ARRAY_NEW_INSTANCE, componentType, 0);
        return array.getClass();
    }

    private static Object[] normalizedArguments(Object[] arguments) {
        return arguments == null ? new Object[0] : arguments;
    }

    private static Object invokeHandle(MethodHandle handle, Object... arguments) throws Throwable {
        return handle.invokeWithArguments(arguments);
    }

    private static Object invokeHandleUnchecked(MethodHandle handle, Object... arguments) {
        try {
            return invokeHandle(handle, arguments);
        } catch (Throwable t) {
            throw failure(t);
        }
    }

    private static Class<?> loadReflectionClass(String name) {
        try {
            return ClassLoader.getSystemClassLoader().loadClass(name);
        } catch (ClassNotFoundException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static MethodHandle findVirtual(Class<?> owner, String name, Class<?> returnType, Class<?>... parameterTypes)
            throws NoSuchMethodException, IllegalAccessException {
        return LOOKUP.findVirtual(owner, name, MethodType.methodType(returnType, parameterTypes)).asFixedArity();
    }

    private static MethodHandle findStatic(Class<?> owner, String name, Class<?> returnType, Class<?>... parameterTypes)
            throws NoSuchMethodException, IllegalAccessException {
        return LOOKUP.findStatic(owner, name, MethodType.methodType(returnType, parameterTypes)).asFixedArity();
    }

    private static RuntimeException failure(Throwable t) {
        if (t instanceof RuntimeException) return (RuntimeException) t;
        if (t instanceof Error) throw (Error) t;
        return new IllegalStateException("Reflection bridge invocation failed", t);
    }
}