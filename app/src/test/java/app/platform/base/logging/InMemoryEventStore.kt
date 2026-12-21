package app.platform.base.logging

/** Очередь в памяти для тестов. */
class InMemoryEventStore : EventStore {
    val events = ArrayList<StoredEvent>()
    private var seq = 0L

    override fun append(event: AppEvent) {
        seq++
        events.add(StoredEvent(seq, event))
    }

    override fun peek(limit: Int): List<StoredEvent> = events.take(limit)

    override fun removeUpTo(seq: Long) {
        events.removeAll { it.seq <= seq }
    }

    override fun size(): Int = events.size
}
