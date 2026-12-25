package shipmastery.util.deferred;

public record DeferredAction(Action action, long timeToPerform) implements Comparable<DeferredAction> {
    @Override
    public int compareTo(DeferredAction other) {
        return Long.compare(timeToPerform, other.timeToPerform);
    }
}
