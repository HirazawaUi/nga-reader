package com.ngareader.ui

import androidx.compose.runtime.saveable.SaverScope
import com.ngareader.core.model.Forum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoardPositionTest {
    @Test
    fun restoresCollectionPageAndScroll() {
        val collection = Forum(fid = -42, name = "合集", stid = 123)
        val position = BoardPosition.open(collection, page = 8, scrollIndex = 31)

        val restored = BoardPosition.StateSaver.restore(requireNotNull(save(position)))

        assertEquals(position, restored)
        assertEquals(collection, restored?.forum)
    }

    @Test
    fun distinguishesHomeFromAnOpenBoardAndNormalizesItsInitialPosition() {
        val forum = Forum(fid = -42, name = "版面")
        val position = BoardPosition.open(forum, page = 0, scrollIndex = -1)

        assertNull(save(null))
        assertEquals(BoardPosition(-42, "版面", null, 1, 0), position)
        assertEquals(position, BoardPosition.StateSaver.restore(requireNotNull(save(position))))
    }

    private fun save(position: BoardPosition?): Any? =
        with(BoardPosition.StateSaver) { SaverScope { true }.save(position) }
}
