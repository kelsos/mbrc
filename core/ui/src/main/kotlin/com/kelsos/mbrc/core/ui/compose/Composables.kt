package com.kelsos.mbrc.core.ui.compose

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import com.kelsos.mbrc.core.common.layout.WindowWidthClass
import com.kelsos.mbrc.core.ui.R
import com.kelsos.mbrc.core.ui.layout.windowWidthClass
import kotlinx.coroutines.flow.first

/**
 * Smallest album grid cell for the current window.
 *
 * A fixed 120dp minimum is a phone number: on a 1280dp tablet it fills the screen with ten columns
 * of thumbnails rather than making the covers bigger, which is the wrong trade for a grid whose
 * whole point is the artwork.
 */
@Composable
@ReadOnlyComposable
fun albumGridMinCellSize(): Dp = when (windowWidthClass()) {
  WindowWidthClass.Compact -> 120.dp
  WindowWidthClass.Medium -> 160.dp
  WindowWidthClass.Expanded -> 200.dp
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteTopAppBar(
  title: String,
  navigationIcon: @Composable (() -> Unit)? = null,
  actions: @Composable () -> Unit = {},
  transparent: Boolean = false
) {
  TopAppBar(
    title = {
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge
      )
    },
    navigationIcon = {
      navigationIcon?.invoke()
    },
    actions = { actions() },
    colors = if (transparent) {
      TopAppBarDefaults.topAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = Color.Transparent
      )
    } else {
      TopAppBarDefaults.topAppBarColors()
    }
  )
}

@Composable
fun DrawerNavigationIcon(onClick: () -> Unit) {
  IconButton(onClick = onClick) {
    Icon(
      imageVector = Icons.Default.Menu,
      contentDescription = stringResource(R.string.drawer_open)
    )
  }
}

@Composable
fun BackNavigationIcon(onClick: () -> Unit) {
  IconButton(onClick = onClick) {
    Icon(
      imageVector = Icons.AutoMirrored.Filled.ArrowBack,
      contentDescription = stringResource(R.string.navigate_back)
    )
  }
}

@Composable
fun EmptyScreen(
  message: String,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.Center
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center
    ) {
      icon?.let {
        Icon(
          imageVector = it,
          contentDescription = null,
          modifier = Modifier.size(72.dp),
          tint = contentColor
        )
        Spacer(modifier = Modifier.size(16.dp))
      }
      Text(
        text = message,
        style = MaterialTheme.typography.bodyLarge,
        color = contentColor,
        textAlign = TextAlign.Center
      )
    }
  }
}

@Composable
fun LoadingScreen(modifier: Modifier = Modifier, message: String? = null) {
  val isInPreview = LocalInspectionMode.current
  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.Center
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center
    ) {
      if (isInPreview) {
        CircularProgressIndicator(progress = { 0.7f })
      } else {
        CircularProgressIndicator()
      }
      message?.let {
        Spacer(modifier = Modifier.size(16.dp))
        Text(
          text = it,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SingleLineRow(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  onLongClick: (() -> Unit)? = null,
  fontWeight: FontWeight? = null,
  leadingContent: @Composable (() -> Unit)? = null,
  trailingContent: @Composable (() -> Unit)? = null
) {
  ListItem(
    headlineContent = {
      Text(
        text = text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        fontWeight = fontWeight
      )
    },
    leadingContent = leadingContent,
    trailingContent = trailingContent,
    modifier = if (onLongClick != null) {
      modifier.combinedClickable(
        onClick = onClick,
        onLongClick = onLongClick
      )
    } else {
      modifier.clickable(onClick = onClick)
    }
  )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DoubleLineRow(
  title: String,
  subtitle: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  onLongClick: (() -> Unit)? = null,
  leadingContent: @Composable (() -> Unit)? = null,
  trailingContent: @Composable (() -> Unit)? = null
) {
  ListItem(
    headlineContent = {
      Text(
        text = title,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    },
    supportingContent = {
      Text(
        text = subtitle,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    },
    leadingContent = leadingContent,
    trailingContent = trailingContent,
    modifier = if (onLongClick != null) {
      modifier.combinedClickable(
        onClick = onClick,
        onLongClick = onLongClick
      )
    } else {
      modifier.clickable(onClick = onClick)
    }
  )
}

@Composable
fun PopupMenu(expanded: Boolean, onDismiss: () -> Unit, items: List<PopupMenuItem>) {
  DropdownMenu(
    expanded = expanded,
    onDismissRequest = onDismiss
  ) {
    items.forEach { item ->
      DropdownMenuItem(
        text = { Text(item.title) },
        onClick = {
          onDismiss()
          item.onClick()
        },
        leadingIcon = item.icon?.let {
          {
            Icon(
              imageVector = it,
              contentDescription = null
            )
          }
        }
      )
    }
  }
}

data class PopupMenuItem(val title: String, val icon: ImageVector? = null, val onClick: () -> Unit)

@Composable
fun MoreOptionsButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  contentDescription: String = stringResource(R.string.menu_overflow_description)
) {
  IconButton(
    onClick = onClick,
    modifier = modifier.size(48.dp)
  ) {
    Icon(
      imageVector = Icons.Default.MoreVert,
      contentDescription = contentDescription
    )
  }
}

@Composable
fun <T : Any> SwipeRefreshScreen(
  items: LazyPagingItems<T>,
  listId: String,
  isRefreshing: Boolean,
  onRefresh: () -> Unit,
  modifier: Modifier = Modifier,
  emptyMessage: String = stringResource(R.string.no_data),
  emptyIcon: ImageVector? = null,
  key: ((T) -> Any)? = null,
  fastScrollEnabled: Boolean = false,
  sectionLabel: ((Int) -> String?)? = null,
  placeholder: @Composable () -> Unit = { ListRowPlaceholder() },
  itemContent: @Composable (T) -> Unit
) {
  PagedScreen(
    items = items,
    emptyMessage = emptyMessage,
    emptyIcon = emptyIcon,
    isRefreshing = isRefreshing,
    onRefresh = onRefresh,
    modifier = modifier
  ) { contentModifier ->
    PagedColumn(
      items = items,
      listId = listId,
      key = key,
      fastScrollEnabled = fastScrollEnabled,
      sectionLabel = sectionLabel,
      placeholder = placeholder,
      modifier = contentModifier,
      itemContent = itemContent
    )
  }
}

/**
 * A simple paging list screen without pull-to-refresh functionality.
 * Use this for drilldown screens where refresh is not needed.
 */
@Composable
fun <T : Any> PagingListScreen(
  items: LazyPagingItems<T>,
  listId: String,
  modifier: Modifier = Modifier,
  emptyMessage: String = stringResource(R.string.no_data),
  emptyIcon: ImageVector? = null,
  key: ((T) -> Any)? = null,
  placeholder: @Composable () -> Unit = { ListRowPlaceholder() },
  itemContent: @Composable (T) -> Unit
) {
  PagedScreen(
    items = items,
    emptyMessage = emptyMessage,
    emptyIcon = emptyIcon,
    isRefreshing = false,
    onRefresh = null,
    modifier = modifier
  ) { contentModifier ->
    PagedColumn(items, listId, key, true, null, placeholder, contentModifier, itemContent)
  }
}

@Composable
fun <T : Any> SwipeRefreshGridScreen(
  items: LazyPagingItems<T>,
  listId: String,
  isRefreshing: Boolean,
  onRefresh: () -> Unit,
  modifier: Modifier = Modifier,
  emptyMessage: String = stringResource(R.string.no_data),
  emptyIcon: ImageVector? = null,
  key: ((T) -> Any)? = null,
  sectionLabel: ((Int) -> String?)? = null,
  placeholder: @Composable () -> Unit = { GridCellPlaceholder() },
  itemContent: @Composable (T) -> Unit
) {
  PagedScreen(
    items = items,
    emptyMessage = emptyMessage,
    emptyIcon = emptyIcon,
    isRefreshing = isRefreshing,
    onRefresh = onRefresh,
    modifier = modifier
  ) { contentModifier ->
    PagedGrid(items, listId, key, sectionLabel, placeholder, contentModifier, itemContent)
  }
}

@Composable
fun <T : Any> PagingGridScreen(
  items: LazyPagingItems<T>,
  listId: String,
  modifier: Modifier = Modifier,
  emptyMessage: String = stringResource(R.string.no_data),
  emptyIcon: ImageVector? = null,
  key: ((T) -> Any)? = null,
  placeholder: @Composable () -> Unit = { GridCellPlaceholder() },
  itemContent: @Composable (T) -> Unit
) {
  PagedScreen(
    items = items,
    emptyMessage = emptyMessage,
    emptyIcon = emptyIcon,
    isRefreshing = false,
    onRefresh = null,
    modifier = modifier
  ) { contentModifier ->
    PagedGrid(items, listId, key, null, placeholder, contentModifier, itemContent)
  }
}

/**
 * The first-load spinner, empty state and load failure shared by every paged screen, handing
 * [modifier] to [content] once rows exist.
 *
 * A non-null [onRefresh] wraps the screen in a [PullToRefreshBox], which takes [modifier] itself
 * and makes the empty and failure states scrollable: the refresh gesture only starts from a
 * scrollable child, so a static placeholder could never be pulled.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T : Any> PagedScreen(
  items: LazyPagingItems<T>,
  emptyMessage: String,
  emptyIcon: ImageVector?,
  isRefreshing: Boolean,
  onRefresh: (() -> Unit)?,
  modifier: Modifier = Modifier,
  content: @Composable (Modifier) -> Unit
) {
  if (onRefresh == null) {
    PagedStates(items, emptyMessage, emptyIcon, scrollablePlaceholder = false, modifier, content)
  } else {
    PullToRefreshBox(
      isRefreshing = isRefreshing,
      onRefresh = onRefresh,
      modifier = modifier
    ) {
      PagedStates(items, emptyMessage, emptyIcon, scrollablePlaceholder = true, content = content)
    }
  }
}

@Composable
private fun <T : Any> PagedStates(
  items: LazyPagingItems<T>,
  emptyMessage: String,
  emptyIcon: ImageVector?,
  scrollablePlaceholder: Boolean,
  modifier: Modifier = Modifier,
  content: @Composable (Modifier) -> Unit
) {
  when (items.loadState.refresh) {
    is LoadState.Loading if items.itemCount == 0 -> {
      LoadingScreen(modifier = modifier)
    }

    is LoadState.NotLoading if items.itemCount == 0 -> {
      PagedPlaceholder(scrollablePlaceholder, modifier) { placeholderModifier ->
        EmptyScreen(
          message = emptyMessage,
          icon = emptyIcon,
          modifier = placeholderModifier
        )
      }
    }

    is LoadState.Error if items.itemCount == 0 -> {
      PagedPlaceholder(scrollablePlaceholder, modifier) { placeholderModifier ->
        ErrorScreen(
          message = stringResource(R.string.paging_load_failed),
          modifier = placeholderModifier,
          onRetry = items::retry
        )
      }
    }

    else -> content(modifier)
  }
}

@Composable
private fun PagedPlaceholder(
  scrollable: Boolean,
  modifier: Modifier = Modifier,
  content: @Composable (Modifier) -> Unit
) {
  if (scrollable) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
      content(
        Modifier
          .fillMaxWidth()
          .heightIn(min = maxHeight)
          .verticalScroll(rememberScrollState())
      )
    }
  } else {
    content(modifier)
  }
}

/**
 * The rows of a paged list with a [FastScrollbar] along its end edge.
 *
 * A slot whose row has not loaded draws [placeholder], which must be about as tall as a real row:
 * the list composes slots until the screen is full, so a zero-height slot would compose every
 * placeholder in the list.
 */
@Composable
private fun <T : Any> PagedColumn(
  items: LazyPagingItems<T>,
  listId: String,
  key: ((T) -> Any)?,
  fastScrollEnabled: Boolean,
  sectionLabel: ((Int) -> String?)?,
  placeholder: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  itemContent: @Composable (T) -> Unit
) {
  val itemKey = rememberPagedItemKey(listId, items, key)
  val listState = rememberLazyListState()
  val scrollbarState = remember(items) { FastScrollbarState() }
  Box(modifier = modifier.fillMaxSize()) {
    LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxSize().hideDuringPreview(scrollbarState)
    ) {
      items(
        count = items.itemCount,
        key = itemKey,
        contentType = { index -> pagedContentType(items, index, "list_item") }
      ) { index ->
        items[index]?.let { itemContent(it) } ?: UnloadedSlot(items, placeholder)
      }

      val append = items.loadState.append
      if (append !is LoadState.NotLoading) {
        item(contentType = "footer") {
          PagingAppendFooter(append = append, onRetry = items::retry)
        }
      }
    }
    if (fastScrollEnabled) {
      RestoreLoadedEnd(scrollbarState, items, { listState.isScrollInProgress }) {
        listState.requestScrollToItem(it)
      }
      ScrollPreview(
        state = scrollbarState,
        visibleItems = { listState.layoutInfo.visibleItemsInfo.size },
        content = placeholder
      )
      FastScrollbar(
        listState = listState,
        itemCount = items.itemCount,
        state = scrollbarState,
        sectionLabel = sectionLabel,
        modifier = Modifier.align(Alignment.TopEnd)
      )
    }
  }
}

/** The grid counterpart of [PagedColumn], with the same [placeholder] contract. */
@Composable
private fun <T : Any> PagedGrid(
  items: LazyPagingItems<T>,
  listId: String,
  key: ((T) -> Any)?,
  sectionLabel: ((Int) -> String?)?,
  placeholder: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  itemContent: @Composable (T) -> Unit
) {
  val itemKey = rememberPagedItemKey(listId, items, key)
  val gridState = rememberLazyGridState()
  val scrollbarState = remember(items) { FastScrollbarState() }
  Box(modifier = modifier.fillMaxSize()) {
    LazyVerticalGrid(
      columns = GridCells.Adaptive(minSize = albumGridMinCellSize()),
      state = gridState,
      modifier = Modifier.fillMaxSize().hideDuringPreview(scrollbarState),
      contentPadding = PaddingValues(8.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      items(
        count = items.itemCount,
        key = itemKey,
        contentType = { index -> pagedContentType(items, index, "grid_item") }
      ) { index ->
        items[index]?.let { itemContent(it) } ?: UnloadedSlot(items, placeholder)
      }

      val append = items.loadState.append
      if (append !is LoadState.NotLoading) {
        item(span = { GridItemSpan(maxLineSpan) }, contentType = "footer") {
          PagingAppendFooter(append = append, onRetry = items::retry)
        }
      }
    }
    RestoreLoadedEnd(scrollbarState, items, { gridState.isScrollInProgress }) {
      gridState.requestScrollToItem(it)
    }
    ScrollPreview(
      state = scrollbarState,
      visibleItems = { gridState.layoutInfo.visibleItemsInfo.size },
      gridColumns = { gridState.layoutInfo.maxSpan },
      content = placeholder
    )
    FastScrollbar(
      gridState = gridState,
      itemCount = items.itemCount,
      state = scrollbarState,
      sectionLabel = sectionLabel,
      modifier = Modifier.align(Alignment.TopEnd)
    )
  }
}

/** Taller loaded rows can push the requested end beyond the placeholder viewport. */
@Composable
private fun <T : Any> RestoreLoadedEnd(
  state: FastScrollbarState,
  items: LazyPagingItems<T>,
  scrolling: () -> Boolean,
  request: (Int) -> Unit
) {
  val end = state.pendingEnd ?: return
  LaunchedEffect(state, end) {
    fun cancelled() = scrolling() || items.itemCount != end + 1 || items.loadState.hasError
    snapshotFlow { cancelled() || items.peek(end) != null }.first { it }
    if (!cancelled() && state.pendingEnd == end) request(end)
    state.pendingEnd = null
  }
}

/**
 * A slot whose row has not loaded: [content], with a retry over it once a page load has
 * failed. In a list with placeholders the append footer sits after the full count, thousands of
 * rows away from the slots that failed, and a prepend after a jump has no footer at all.
 */
@Composable
fun <T : Any> UnloadedSlot(items: LazyPagingItems<T>, content: @Composable () -> Unit) {
  Box(contentAlignment = Alignment.Center) {
    content()
    if (items.loadState.hasError) {
      TextButton(onClick = items::retry) {
        Text(stringResource(R.string.action_retry))
      }
    }
  }
}

private fun Modifier.hideDuringPreview(state: FastScrollbarState) = drawWithContent {
  if (!state.isDragging) drawContent()
}

@Composable
private fun ScrollPreview(
  state: FastScrollbarState,
  visibleItems: () -> Int,
  gridColumns: (() -> Int)? = null,
  content: @Composable () -> Unit
) {
  if (!state.isDragging) return
  val columns = gridColumns?.invoke()?.coerceAtLeast(1) ?: 1
  val spacing = if (gridColumns == null) 0.dp else 8.dp
  val rows = (visibleItems() + columns - 1) / columns
  Column(
    modifier = Modifier.fillMaxSize().padding(spacing),
    verticalArrangement = Arrangement.spacedBy(spacing)
  ) {
    repeat(rows) {
      if (columns == 1) {
        content()
      } else {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
          repeat(columns) { Box(Modifier.weight(1f)) { content() } }
        }
      }
    }
  }
}

private fun <T : Any> pagedContentType(items: LazyPagingItems<T>, index: Int, loaded: String) =
  if (items.peek(index) == null) PLACEHOLDER_CONTENT_TYPE else loaded

private const val PLACEHOLDER_CONTENT_TYPE = "placeholder"

@Composable
fun ListRowPlaceholder(
  modifier: Modifier = Modifier,
  showSubtitle: Boolean = false,
  showCover: Boolean = showSubtitle
) {
  val tint = MaterialTheme.colorScheme.onSurface
  val shape = RoundedCornerShape(4.dp)
  Row(
    modifier = modifier
      .fillMaxWidth()
      .height(if (showSubtitle) TWO_LINE_ROW_HEIGHT else ONE_LINE_ROW_HEIGHT)
      .padding(start = 16.dp, end = 64.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    Spacer(
      Modifier
        .size(if (showCover) 48.dp else 24.dp)
        .background(tint.copy(alpha = 0.10f), shape)
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Spacer(
        Modifier
          .fillMaxWidth(PLACEHOLDER_TITLE_FRACTION)
          .height(12.dp)
          .background(tint.copy(alpha = 0.14f), shape)
      )
      if (showSubtitle) {
        Spacer(
          Modifier
            .fillMaxWidth(PLACEHOLDER_SUBTITLE_FRACTION)
            .height(10.dp)
            .background(tint.copy(alpha = 0.09f), shape)
        )
      }
    }
  }
}

/** An unloaded cell in a paged album grid: a square cover above two lines of small text. */
@Composable
fun GridCellPlaceholder(modifier: Modifier = Modifier) {
  Column(modifier = modifier.fillMaxWidth()) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .aspectRatio(1f)
        .background(
          color = MaterialTheme.colorScheme.surfaceVariant,
          shape = RoundedCornerShape(4.dp)
        )
    )
    Spacer(modifier = Modifier.height(GRID_CELL_CAPTION_HEIGHT))
  }
}

private const val PLACEHOLDER_TITLE_FRACTION = 0.65f
private const val PLACEHOLDER_SUBTITLE_FRACTION = 0.45f

private val ONE_LINE_ROW_HEIGHT = 64.dp
private val TWO_LINE_ROW_HEIGHT = 72.dp
private val GRID_CELL_CAPTION_HEIGHT = 44.dp

@Composable
private fun <T : Any> rememberPagedItemKey(
  listId: String,
  items: LazyPagingItems<T>,
  key: ((T) -> Any)?
): ((Int) -> Any)? = remember(listId, items, key) {
  key?.let { keyFunc -> pagedItemKey(listId, items, keyFunc) }
}

/**
 * The row after the last loaded item while the next page is loading or has failed to load, given
 * the list's [append] state. A failed page gets a retry, since paging never asks for it again on
 * its own.
 */
@Composable
fun PagingAppendFooter(append: LoadState, onRetry: () -> Unit, modifier: Modifier = Modifier) {
  Box(
    modifier = modifier
      .fillMaxWidth()
      .padding(16.dp),
    contentAlignment = Alignment.Center
  ) {
    if (append is LoadState.Error) {
      TextButton(onClick = onRetry) {
        Text(stringResource(R.string.action_retry))
      }
    } else {
      CircularProgressIndicator()
    }
  }
}

@Composable
fun ErrorScreen(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.Center
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center
    ) {
      Text(
        text = message,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center
      )
      onRetry?.let {
        Spacer(modifier = Modifier.size(16.dp))
        TextButton(onClick = it) {
          Text(stringResource(R.string.action_retry))
        }
      }
    }
  }
}
