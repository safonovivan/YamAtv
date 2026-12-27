@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.safonov.yamatv14.ui.focus

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState

/**
 * Держит вокруг сфокусированного элемента запас marginPx (горизонтальные полосы,
 * диалоги и т.п.), чтобы рамка/масштаб карточки не обрезались у края экрана.
 */
class MarginBringIntoViewSpec(private val marginPx: Float) : BringIntoViewSpec {
    @Suppress("DEPRECATION")
    override val scrollAnimationSpec: AnimationSpec<Float> =
        spring(dampingRatio = 1f, stiffness = 350f)

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        marginScrollDistance(offset, size, containerSize, marginPx)
}

/**
 * Bring-into-view для вертикальных списков и сетки:
 * - обычные элементы — с запасом marginPx от краёв;
 * - если фокус на верхнем элементе списка (topKeys — первый ряд верхнего блока),
 *   список докручивается до самого верха (показывая заголовок) тем же самым движением
 *   bring-into-view, что и обычная прокрутка: без отдельной анимации, задержек и рывков;
 * - для элементов с подписью снизу (bottomMarginByKey) снизу держится увеличенный запас.
 */
class VerticalBringIntoViewSpec(
    private val marginPx: Float,
    private val topKeys: Set<String>,
    private val coordinator: FocusCoordinator,
    private val listState: LazyListState? = null,
    private val gridState: LazyGridState? = null,
    private val bottomMarginByKey: Map<String, Float> = emptyMap()
) : BringIntoViewSpec {
    @Suppress("DEPRECATION")
    override val scrollAnimationSpec: AnimationSpec<Float> =
        spring(dampingRatio = 1f, stiffness = 350f)

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val key = coordinator.currentKey
        if (key in topKeys) {
            val distance = distanceToTop()
            if (distance > 1f) return -distance
        }
        distanceToRowTitle(offset)?.let { return it }
        val bottomMargin = bottomMarginByKey[key] ?: marginPx
        return marginScrollDistance(offset, size, containerSize, marginPx, bottomMargin)
    }

    /**
     * Полоса Главной — один элемент списка «заголовок + лента», а bring-into-view фокуса
     * целится в прямоугольник самой карточки: при движении вверх заголовок полосы
     * остаётся над верхним краем экрана. Если сфокусированная карточка лежит внутри такого
     * элемента и его начало ушло выше отступа marginPx, поднимаем список к началу элемента —
     * заголовок полосы снова виден (тем же spring-скроллом, без отдельной анимации).
     */
    private fun distanceToRowTitle(childOffset: Float): Float? {
        val state = listState ?: return null
        val item = state.layoutInfo.visibleItemsInfo.firstOrNull { info ->
            val top = info.offset.toFloat()
            childOffset >= top && childOffset < top + info.size
        } ?: return null
        return rowTitleScrollDistance(item.offset.toFloat(), marginPx, isTopBlock = item.index == 0)
    }

    private fun distanceToTop(): Float {
        listState?.let { state ->
            val layout = state.layoutInfo
            val visible = layout.visibleItemsInfo
            if (visible.isEmpty()) return 0f
            val first = visible.first()
            val avg = visible.sumOf { it.size }.toFloat() / visible.size
            return (first.index * avg + layout.beforeContentPadding - first.offset).coerceAtLeast(0f)
        }
        gridState?.let { state ->
            val layout = state.layoutInfo
            val visible = layout.visibleItemsInfo
            if (visible.isEmpty()) return 0f
            val first = visible.minByOrNull { it.index } ?: return 0f
            // Верхний блок сетки — её элемент index 0: его верх = beforeContentPadding,
            // поэтому позиция скролла = beforeContentPadding - offset.y.
            if (first.index != 0) return 0f
            return (layout.beforeContentPadding - first.offset.y).toFloat().coerceAtLeast(0f)
        }
        return 0f
    }
}

/**
 * Bring-into-view для горизонтальной «полосы» (LazyRow):
 * - элемент свободно перемещается в первых колонках (offset от marginPx до anchorPx);
 * - дойдя до якорной колонки (anchorPx), фокус остаётся в ней, а полоса прокручивается
 *   под фокусом (при движении вправо — влево едут карточки, при движении влево — наоборот);
 * - у начала/конца полосы прокрутка упирается в край (scroll 0 / max), и фокус снова
 *   ходит по видимым колонкам.
 */
class RowAnchorBringIntoViewSpec(
    private val marginPx: Float,
    private val anchorPx: Float
) : BringIntoViewSpec {
    @Suppress("DEPRECATION")
    override val scrollAnimationSpec: AnimationSpec<Float> =
        spring(dampingRatio = 1f, stiffness = 350f)

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        rowAnchorScrollDistance(offset, marginPx, anchorPx)
}

/**
 * Дистанция скролла для якорной полосы/ленты: до якорной колонки фокус ходит свободно
 * (offset между marginPx и anchorPx), дальше полоса едет под фокусом, удерживая элемент
 * в якорной колонке; у начала — с запасом marginPx.
 */
internal fun rowAnchorScrollDistance(offset: Float, marginPx: Float, anchorPx: Float): Float = when {
    offset < marginPx -> offset - marginPx
    offset > anchorPx -> offset - anchorPx
    else -> 0f
}

/**
 * Дистанция скролла, чтобы показать заголовок полосы (верх элемента списка) при фокусе
 * на её карточке: отрицательная — поднять список к началу элемента; null — не нужно
 * (элемент и так ниже отступа или это верхний блок Главной, им управляют topKeys).
 */
internal fun rowTitleScrollDistance(itemOffset: Float, marginPx: Float, isTopBlock: Boolean): Float? {
    if (isTopBlock) return null
    val distance = itemOffset - marginPx
    return if (distance < -1f) distance else null
}

private fun marginScrollDistance(
    offset: Float,
    size: Float,
    containerSize: Float,
    marginPx: Float,
    bottomMarginPx: Float = marginPx
): Float {
    val start = marginPx
    val end = containerSize - bottomMarginPx
    return when {
        offset < start && offset + size > end -> 0f
        offset < start -> offset - start
        offset + size > end -> offset + size - end
        else -> 0f
    }
}
