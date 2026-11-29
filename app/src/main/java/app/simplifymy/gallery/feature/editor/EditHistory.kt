package app.simplifymy.gallery.feature.editor

class EditHistory<T>(private val limit: Int = 50) {

    private val past = ArrayDeque<T>()
    private val future = ArrayDeque<T>()

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    fun record(before: T) {
        past.addLast(before)
        if (past.size > limit) past.removeFirst()
        future.clear()
    }

    fun undo(current: T): T? = past.removeLastOrNull()?.also { future.addLast(current) }

    fun redo(current: T): T? = future.removeLastOrNull()?.also { past.addLast(current) }
}
