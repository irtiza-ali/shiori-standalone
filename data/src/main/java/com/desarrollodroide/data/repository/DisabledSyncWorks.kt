package com.desarrollodroide.data.repository

import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.EditedField
import com.desarrollodroide.model.PendingJob
import com.desarrollodroide.model.SyncOperationType
import com.desarrollodroide.model.UpdateCachePayload
import kotlinx.coroutines.flow.flowOf

internal object DisabledSyncWorks : SyncWorks {
    override fun scheduleSyncWork(
        operationType: SyncOperationType,
        bookmark: Bookmark,
        updateCachePayload: UpdateCachePayload?,
        removedTagNames: Set<String>,
        editedFields: Set<EditedField>,
    ) = Unit

    override fun getPendingJobs() = flowOf(emptyList<PendingJob>())
    override fun cancelAllSyncWorkers() = Unit
    override suspend fun retryAllPendingJobs() = Unit
    override suspend fun pendingTagRemovals(bookmarkId: Int) = emptySet<String>()
    override suspend fun pendingEditedFields(bookmarkId: Int) = emptySet<EditedField>()
    override suspend fun hasDeleteFor(bookmarkId: Int) = false
    override suspend fun bookmarkIdsWithPendingChanges() = emptySet<Int>()
}
