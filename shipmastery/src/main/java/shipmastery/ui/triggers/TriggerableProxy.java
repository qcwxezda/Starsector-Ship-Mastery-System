package shipmastery.ui.triggers;

import shipmastery.util.ReflectionBridge;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;


public abstract class TriggerableProxy implements Triggerable {

    private static final MethodHandle INVOKE_HANDLER;

    static {
        try {
            INVOKE_HANDLER = MethodHandles.lookup().findVirtual(
                    BaseInvocationHandler.class,
                    "invoke",
                    MethodType.methodType(Object.class, Object.class, Object.class, Object[].class));
        } catch (NoSuchMethodException | IllegalAccessException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** [proxy] implements an obfuscated interface
     *  in com.fs.starfarer.ui. Need a proxy in order to avoid using the interface name, which
     *  is obfuscated. */
    private final Object proxy;

    /** Creates a proxy for the "trigger-like" interface [interfc] in the obfuscated game code.
     *  Said interface should have a single method named [methodName].
     *  The method should have return type [void].
     *  When the proxy's method gets called, re-routes the method call to [this.trigger]. */
    public TriggerableProxy(Class<?> interfc, final String methodName) {
        BaseInvocationHandler handler = new BaseInvocationHandler(true) {
            @Override
            public Object invoke(Object proxy, Object method, Object[] args) throws UnsupportedOperationException {
                if (ReflectionBridge.getMethodName(method).equals(methodName)) {
                    trigger(args == null ? new Object[0] : args);
                    return null;
                }
                return super.invoke(proxy, method, args);
            }
        };
        proxy = ReflectionBridge.createProxy(
                interfc, INVOKE_HANDLER.bindTo(handler));
    }

    public static class BaseInvocationHandler {

        private final boolean throwException;

        public BaseInvocationHandler(boolean throwException) {
            this.throwException = throwException;
        }

        public Object invoke(Object proxy, Object method, Object[] args) throws UnsupportedOperationException {
            String methodName = ReflectionBridge.getMethodName(method);
            if (args == null) args = new Object[0];
            if (methodName.equals("equals") && args.length == 1) {
                return proxy == args[0];
            }
            if (methodName.equals("hashCode") && args.length == 0) {
                return System.identityHashCode(proxy);
            }
            if (methodName.equals("toString") && args.length == 0) {
                return proxy.getClass() + "@" + Integer.toHexString(System.identityHashCode(proxy));
            }
            if (throwException) {
                throw new UnsupportedOperationException("Method " + methodName + " not supported by this callback.");
            }
            return null;
        }
    }

    public Object getProxy() {
        return proxy;
    }

    @Override
    public abstract void trigger(Object... args);
}
