package app.simplifymy.gallery.core.model

data class FolderNode(
    val name: String,
    val path: String,
    val bucketIds: List<Long>,
    val itemCount: Int,
    val children: List<FolderNode> = emptyList(),
) {
    val key: String get() = path.ifEmpty { "#${bucketIds.first()}" }
}

data class FolderTreeRow(
    val node: FolderNode,
    val parent: FolderNode?,
    val guides: List<Boolean>,
) {
    val depth: Int get() = guides.size
}

fun folderTree(folders: List<FolderEntry>): List<FolderNode> {
    val root = PathDir("")
    val orphans = mutableListOf<FolderNode>()
    folders.forEach { folder ->
        val segments = folder.path.split('/').filter(String::isNotEmpty)
        if (segments.isEmpty()) {
            orphans += FolderNode(folder.name, "", listOf(folder.bucketId), folder.itemCount)
        } else {
            segments.fold(root) { dir, segment -> dir.child(segment) }.folders += folder
        }
    }
    return (root.children.values.map(PathDir::toNode) + orphans).sortedBy { it.name.lowercase() }
}

fun flattenTree(nodes: List<FolderNode>): List<FolderTreeRow> {
    val rows = mutableListOf<FolderTreeRow>()
    fun visit(siblings: List<FolderNode>, parent: FolderNode?, ancestry: List<Boolean>) {
        siblings.forEachIndexed { index, node ->
            val guides = if (parent == null) emptyList() else ancestry + (index < siblings.lastIndex)
            rows += FolderTreeRow(node, parent, guides)
            visit(node.children, node, guides)
        }
    }
    visit(nodes, null, emptyList())
    return rows
}

fun fullyIgnoredNodes(nodes: List<FolderNode>, ignored: Set<Long>): List<FolderNode> =
    nodes.flatMap { node ->
        if (node.bucketIds.all { it in ignored }) listOf(node) else fullyIgnoredNodes(node.children, ignored)
    }

fun ignoredRoots(folders: List<FolderEntry>, ignored: Set<Long>, saved: List<String>): List<String> {
    val stillIgnored = saved.filter { root -> folders.none { it.path.startsWith(root) && it.bucketId !in ignored } }
    val current = fullyIgnoredNodes(folderTree(folders), ignored).map(FolderNode::path).filter(String::isNotEmpty)
    return (stillIgnored + current).distinct()
}

private class PathDir(val path: String) {
    val children = LinkedHashMap<String, PathDir>()
    val folders = mutableListOf<FolderEntry>()

    fun child(segment: String): PathDir = children.getOrPut(segment) { PathDir("$path$segment/") }

    fun toNode(): FolderNode {
        val kids = children.values.map(PathDir::toNode).sortedBy { it.name.lowercase() }
        if (folders.isEmpty() && kids.size == 1) return kids.single()
        return FolderNode(
            name = folders.firstOrNull()?.name ?: path.trimEnd('/').substringAfterLast('/'),
            path = path,
            bucketIds = folders.map(FolderEntry::bucketId) + kids.flatMap(FolderNode::bucketIds),
            itemCount = folders.sumOf(FolderEntry::itemCount) + kids.sumOf(FolderNode::itemCount),
            children = kids,
        )
    }
}
