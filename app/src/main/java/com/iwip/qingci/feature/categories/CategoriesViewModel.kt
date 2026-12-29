package com.iwip.qingci.feature.categories

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iwip.qingci.R
import com.iwip.qingci.data.db.dao.CategoryDao
import com.iwip.qingci.data.db.entity.CategoryEntity
import com.iwip.qingci.domain.model.BudgetMergePolicy
import com.iwip.qingci.domain.model.CategoryType
import com.iwip.qingci.domain.usecase.ArchiveCategoryResult
import com.iwip.qingci.domain.usecase.ArchiveCategoryUseCase
import com.iwip.qingci.domain.usecase.CategoryMergeError
import com.iwip.qingci.domain.usecase.CleanEmptyCategoriesUseCase
import com.iwip.qingci.domain.usecase.DeleteCategoryResult
import com.iwip.qingci.domain.usecase.DeleteCategoryUseCase
import com.iwip.qingci.domain.usecase.MergeCategoryPreviewResult
import com.iwip.qingci.domain.usecase.MergeCategoryResult
import com.iwip.qingci.domain.usecase.MergeCategoryUseCase
import com.iwip.qingci.domain.usecase.ReorderCategoriesUseCase
import com.iwip.qingci.domain.usecase.RestoreCategoryUseCase
import com.iwip.qingci.domain.usecase.SaveCategoryResult
import com.iwip.qingci.domain.usecase.SaveCategoryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 分类管理行：分类 + 引用统计（决定使用数展示、能否删除、归档前是否提示停用预算）。 */
data class CategoryRow(
    val category: CategoryEntity,
    val txnCount: Int,
    val activeTxnCount: Int,
    val budgetCount: Int,
    val enabledBudgetCount: Int,
    val ruleCount: Int,
    val aliasCount: Int,
) {
    /** 无任何流水（含回收站）、预算、周期规则、语音别名引用 */
    val isUsed: Boolean get() = txnCount > 0 || budgetCount > 0 || ruleCount > 0 || aliasCount > 0
    val canDelete: Boolean get() = !isUsed
}

/** 分类管理页状态（全量分类 + 当前分组标签，按分组与归档状态派生展示列表）。 */
data class CategoriesUiState(
    val loading: Boolean = true,
    val type: CategoryType = CategoryType.EXPENSE,
    val allRows: List<CategoryRow> = emptyList(),
) {
    val currentRows: List<CategoryRow> get() = allRows.filter { it.category.type == type }
    val activeRows: List<CategoryRow> get() = currentRows.filter { !it.category.archived }
    val archivedRows: List<CategoryRow> get() = currentRows.filter { it.category.archived }

    /** 当前分组下未归档、且没有任何引用的空分类（空分类清理候选） */
    val emptyRows: List<CategoryRow> get() = activeRows.filter { !it.isUsed }
}

/** 分类管理页一次性事件。 */
sealed interface CategoriesEvent {
    data object Saved : CategoriesEvent
    data class SaveFailed(@StringRes val messageRes: Int) : CategoriesEvent
    data class Archived(val id: Long, val name: String, val disabledBudgets: Int) : CategoriesEvent
    data class Restored(val name: String) : CategoriesEvent
    data class Deleted(val name: String) : CategoriesEvent
    data class DeleteFailed(@StringRes val messageRes: Int) : CategoriesEvent
    data class Cleaned(val deleted: Int, val skipped: Int) : CategoriesEvent
    data class Merged(val sourceName: String, val targetName: String, val movedTxns: Int) : CategoriesEvent
    data class MergeFailed(@StringRes val messageRes: Int) : CategoriesEvent
    data class Error(@StringRes val messageRes: Int) : CategoriesEvent
}

@HiltViewModel
class CategoriesViewModel @Inject constructor(
    categoryDao: CategoryDao,
    private val saveCategoryUseCase: SaveCategoryUseCase,
    private val archiveCategoryUseCase: ArchiveCategoryUseCase,
    private val restoreCategoryUseCase: RestoreCategoryUseCase,
    private val deleteCategoryUseCase: DeleteCategoryUseCase,
    private val reorderCategoriesUseCase: ReorderCategoriesUseCase,
    private val cleanEmptyCategoriesUseCase: CleanEmptyCategoriesUseCase,
    private val mergeCategoryUseCase: MergeCategoryUseCase,
) : ViewModel() {

    private val selectedType = MutableStateFlow(CategoryType.EXPENSE)

    val uiState: StateFlow<CategoriesUiState> = combine(
        categoryDao.observeAll(),
        categoryDao.observeUsages(),
        selectedType,
    ) { categories, usages, type ->
        val usageById = usages.associateBy { it.categoryId }
        val rows = categories
            .sortedWith(compareBy<CategoryEntity>({ it.archived }, { it.sortOrder }, { it.id }))
            .map { category ->
                val usage = usageById[category.id]
                CategoryRow(
                    category = category,
                    txnCount = usage?.txnCount ?: 0,
                    activeTxnCount = usage?.activeTxnCount ?: 0,
                    budgetCount = usage?.budgetCount ?: 0,
                    enabledBudgetCount = usage?.enabledBudgetCount ?: 0,
                    ruleCount = usage?.ruleCount ?: 0,
                    aliasCount = usage?.aliasCount ?: 0,
                )
            }
        CategoriesUiState(loading = false, type = type, allRows = rows)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoriesUiState())

    private val _events = MutableSharedFlow<CategoriesEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    fun selectType(type: CategoryType) {
        selectedType.value = type
    }

    fun saveCategory(categoryId: Long?, type: CategoryType, rawName: String, icon: String, color: String) {
        viewModelScope.launch {
            when (val result = saveCategoryUseCase(categoryId, type, rawName, icon, color)) {
                is SaveCategoryResult.Saved -> _events.emit(CategoriesEvent.Saved)
                is SaveCategoryResult.Invalid -> _events.emit(CategoriesEvent.SaveFailed(result.error.messageRes()))
            }
        }
    }

    fun archiveCategory(row: CategoryRow) {
        viewModelScope.launch {
            when (val result = archiveCategoryUseCase(row.category.id)) {
                is ArchiveCategoryResult.Archived -> _events.emit(
                    CategoriesEvent.Archived(row.category.id, row.category.name, result.disabledBudgets),
                )
                is ArchiveCategoryResult.Failed -> _events.emit(CategoriesEvent.Error(result.error.messageRes()))
            }
        }
    }

    fun restoreCategory(categoryId: Long, name: String) {
        viewModelScope.launch {
            if (restoreCategoryUseCase(categoryId)) {
                _events.emit(CategoriesEvent.Restored(name))
            } else {
                _events.emit(CategoriesEvent.Error(R.string.category_err_not_found))
            }
        }
    }

    fun deleteCategory(row: CategoryRow) {
        viewModelScope.launch {
            when (val result = deleteCategoryUseCase(row.category.id)) {
                DeleteCategoryResult.Deleted -> _events.emit(CategoriesEvent.Deleted(row.category.name))
                is DeleteCategoryResult.Invalid -> _events.emit(CategoriesEvent.DeleteFailed(result.error.messageRes()))
            }
        }
    }

    /** 拖拽排序结束后持久化新顺序（仅当前分组未归档分类）。 */
    fun reorderCategories(type: CategoryType, orderedIds: List<Long>) {
        viewModelScope.launch {
            reorderCategoriesUseCase(type, orderedIds)
        }
    }

    /** 批量清理勾选的空分类（用例内会再次复核引用，期间被引用的自动跳过）。 */
    fun cleanEmptyCategories(ids: List<Long>) {
        viewModelScope.launch {
            val result = cleanEmptyCategoriesUseCase(ids)
            _events.emit(CategoriesEvent.Cleaned(result.deleted, result.skipped))
        }
    }

    /** 合并前预览（只读；合并弹层在选中目标后调用）。 */
    suspend fun previewMerge(sourceId: Long, targetId: Long): MergeCategoryPreviewResult =
        mergeCategoryUseCase.preview(sourceId, targetId)

    /** 执行合并：单事务迁移并删除源分类，结果通过事件反馈给界面。 */
    fun mergeCategory(sourceId: Long, targetId: Long, policy: BudgetMergePolicy?) {
        viewModelScope.launch {
            when (val result = mergeCategoryUseCase(sourceId, targetId, policy)) {
                is MergeCategoryResult.Merged -> _events.emit(
                    CategoriesEvent.Merged(result.sourceName, result.targetName, result.movedTxns),
                )
                is MergeCategoryResult.Invalid -> _events.emit(CategoriesEvent.MergeFailed(result.error.messageRes()))
            }
        }
    }

    /** 合并错误文案资源（预览与执行共用）。 */
    fun mergeErrorRes(error: CategoryMergeError): Int = error.messageRes()

    private fun CategoryMergeError.messageRes(): Int = when (this) {
        CategoryMergeError.SOURCE_NOT_FOUND -> R.string.category_merge_err_source_missing
        CategoryMergeError.TARGET_NOT_FOUND -> R.string.category_merge_err_target_missing
        CategoryMergeError.SAME_CATEGORY -> R.string.category_merge_err_same
        CategoryMergeError.TYPE_MISMATCH -> R.string.category_merge_err_type
        CategoryMergeError.TARGET_ARCHIVED -> R.string.category_merge_err_target_archived
        CategoryMergeError.BUDGET_POLICY_REQUIRED -> R.string.category_merge_err_budget_policy
        CategoryMergeError.FAILED -> R.string.category_merge_err_failed
    }

    private fun SaveCategoryResult.Error.messageRes(): Int = when (this) {
        SaveCategoryResult.Error.EMPTY_NAME -> R.string.category_err_empty
        SaveCategoryResult.Error.NAME_TOO_LONG -> R.string.category_err_long
        SaveCategoryResult.Error.DUPLICATE_NAME -> R.string.category_err_dup
        SaveCategoryResult.Error.NAME_TAKEN_BY_ARCHIVED -> R.string.category_err_archived
        SaveCategoryResult.Error.NOT_FOUND -> R.string.category_err_not_found
        SaveCategoryResult.Error.FAILED -> R.string.category_err_failed
    }

    private fun ArchiveCategoryResult.Error.messageRes(): Int = when (this) {
        ArchiveCategoryResult.Error.NOT_FOUND -> R.string.category_err_not_found
        ArchiveCategoryResult.Error.ALREADY_ARCHIVED -> R.string.category_err_failed
    }

    private fun DeleteCategoryResult.Error.messageRes(): Int = when (this) {
        DeleteCategoryResult.Error.NOT_FOUND -> R.string.category_err_not_found
        DeleteCategoryResult.Error.IN_USE -> R.string.category_delete_in_use
    }
}
