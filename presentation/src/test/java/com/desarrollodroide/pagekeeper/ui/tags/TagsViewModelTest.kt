package com.desarrollodroide.pagekeeper.ui.tags

import com.desarrollodroide.common.result.Result
import com.desarrollodroide.data.repository.DuplicateTagNameException
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import com.desarrollodroide.pagekeeper.R
import com.desarrollodroide.model.Tag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class TagsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeEach
    fun installDispatcher() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun removeDispatcher() = Dispatchers.resetMain()

    @Test
    fun `a duplicate rename reports the validation reason`() = runTest(dispatcher) {
        val library = mock<LocalBookmarkLibrary>()
        val tag = Tag(id = 1, name = "Reading")
        whenever(library.getLocalTags()).thenReturn(flowOf(listOf(tag)))
        whenever(library.renameTag(tag.id, "History")).thenReturn(
            flowOf(Result.Error(Result.ErrorType.Unknown(DuplicateTagNameException())))
        )
        val model = TagsViewModel(library)
        model.renameTag(tag, "History")
        testScheduler.runCurrent()
        verify(library).renameTag(tag.id, "History")
        assertEquals(R.string.tag_name_duplicate, model.actionError.value)
    }
}
