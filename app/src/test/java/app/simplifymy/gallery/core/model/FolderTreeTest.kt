package app.simplifymy.gallery.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderTreeTest {

    private val folders = listOf(
        FolderEntry(1, "Place-1", "ABC/Image_1/Place-1/", 530),
        FolderEntry(2, "Place-2", "ABC/Image_1/Place-2/", 282),
        FolderEntry(3, "Place-1", "ABC/Image_2/Place-1/", 436),
        FolderEntry(4, "Camera", "DCIM/Camera/", 3412),
        FolderEntry(5, "Gone", "", 0),
    )

    @Test
    fun groupsFoldersUnderTheirCommonParents() {
        val tree = folderTree(folders)
        assertEquals(listOf("ABC", "Camera", "Gone"), tree.map { it.name })
        val abc = tree.first()
        assertEquals(listOf(1L, 2L, 3L), abc.bucketIds.sorted())
        assertEquals(1248, abc.itemCount)
        assertEquals(listOf("ABC/Image_1/", "ABC/Image_2/Place-1/"), abc.children.map { it.path })
    }

    @Test
    fun flattensWithGuidesForContinuingBranches() {
        val rows = flattenTree(folderTree(folders))
        assertEquals(
            listOf("ABC/", "ABC/Image_1/", "ABC/Image_1/Place-1/", "ABC/Image_1/Place-2/", "ABC/Image_2/Place-1/", "DCIM/Camera/", "#5"),
            rows.map { it.node.key },
        )
        assertEquals(listOf(true, true), rows[2].guides)
        assertEquals(listOf(true, false), rows[3].guides)
        assertEquals(listOf(false), rows[4].guides)
    }

    @Test
    fun aFullyIgnoredParentBecomesTheOnlyRoot() {
        assertEquals(listOf("ABC/"), ignoredRoots(folders, setOf(1, 2, 3), emptyList()))
    }

    @Test
    fun aPartlyIgnoredParentLeavesOnlyItsIgnoredBranches() {
        assertEquals(listOf("ABC/Image_1/"), ignoredRoots(folders, setOf(1, 2), listOf("ABC/")))
    }

    @Test
    fun aSavedRootSurvivesWhileNothingInsideItIsShown() {
        val single = listOf(folders[0], folders[3])
        assertEquals(listOf("ABC/", "ABC/Image_1/Place-1/"), ignoredRoots(single, setOf(1), listOf("ABC/")))
        assertEquals(listOf("ABC/"), ignoredRoots(listOf(folders[3]), emptySet(), listOf("ABC/")))
        assertEquals(emptyList<String>(), ignoredRoots(single, emptySet(), listOf("ABC/")))
    }

    @Test
    fun foldersWithoutAPathNeverBecomeRoots() {
        assertEquals(emptyList<String>(), ignoredRoots(folders, setOf(5), emptyList()))
    }
}
