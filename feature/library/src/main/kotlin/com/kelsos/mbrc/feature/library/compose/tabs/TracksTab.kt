package com.kelsos.mbrc.feature.library.compose.tabs

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.kelsos.mbrc.core.common.settings.SortOrder
import com.kelsos.mbrc.core.common.settings.SortPreference
import com.kelsos.mbrc.core.common.settings.TrackSortField
import com.kelsos.mbrc.core.common.settings.TrackSortPreference
import com.kelsos.mbrc.core.data.library.track.Track
import com.kelsos.mbrc.core.queue.Queue
import com.kelsos.mbrc.core.ui.compose.ListRowPlaceholder
import com.kelsos.mbrc.feature.library.R
import com.kelsos.mbrc.feature.library.compose.SortBottomSheet
import com.kelsos.mbrc.feature.library.compose.SortOption
import com.kelsos.mbrc.feature.library.compose.components.TrackListItem
import com.kelsos.mbrc.feature.library.tracks.BrowseTrackViewModel
import org.koin.androidx.compose.koinViewModel

private val trackSortOptions = listOf(
  SortOption(TrackSortField.TITLE, R.string.sort_by_track_title),
  SortOption(TrackSortField.ARTIST, R.string.sort_by_artist),
  SortOption(TrackSortField.ALBUM, R.string.sort_by_album),
  SortOption(TrackSortField.ALBUM_ARTIST, R.string.sort_by_album_artist)
)

@Composable
fun TracksTab(
  snackbarHostState: SnackbarHostState,
  isSyncing: Boolean,
  showSortSheet: Boolean,
  onDismissSortSheet: () -> Unit,
  onSync: () -> Unit,
  modifier: Modifier = Modifier,
  viewModel: BrowseTrackViewModel = koinViewModel()
) {
  val tracks = viewModel.tracks.collectAsLazyPagingItems()
  val artworkReady = rememberTrackArtworkReady(tracks)
  val sections by viewModel.sections.collectAsStateWithLifecycle(initialValue = null)
  val showSync by viewModel.showSync.collectAsStateWithLifecycle(initialValue = true)
  val sortPreference by viewModel.sortPreference.collectAsStateWithLifecycle(
    initialValue = SortPreference(TrackSortField.TITLE, SortOrder.ASC)
  )

  LibraryBrowseTab(
    items = tracks,
    queueResults = viewModel.queueResults,
    snackbarHostState = snackbarHostState,
    syncState = SyncState(
      isSyncing = isSyncing,
      showSync = showSync,
      onSync = onSync
    ),
    emptyState = EmptyState(
      message = stringResource(R.string.common_empty_no_tracks),
      icon = Icons.Default.MusicNote
    ),
    itemKey = { it.id },
    sectionLabel = sections?.let { it::labelAt },
    listId = "library-tracks",
    modifier = modifier,
    listPlaceholder = { ListRowPlaceholder(showSubtitle = true) }
  ) { track ->
    TrackListItem(
      track = track,
      artworkReady = { artworkReady.value },
      onClick = { viewModel.queue(Queue.Default, track) },
      onQueue = { queue -> viewModel.queue(queue, track) }
    )
  }

  if (showSortSheet) {
    TrackSortSheet(
      preference = sortPreference,
      onSortSelected = viewModel::updateSortPreference,
      onDismiss = onDismissSortSheet
    )
  }
}

@Composable
internal fun TrackSortSheet(
  preference: TrackSortPreference,
  onSortSelected: (TrackSortPreference) -> Unit,
  onDismiss: () -> Unit
) {
  SortBottomSheet(
    title = stringResource(R.string.sort_title),
    options = trackSortOptions,
    selectedField = preference.field,
    selectedOrder = preference.order,
    onSortSelected = { field, order -> onSortSelected(TrackSortPreference(field, order)) },
    onDismiss = onDismiss
  )
}

@Composable
internal fun rememberTrackArtworkReady(tracks: LazyPagingItems<Track>): State<Boolean> {
  val snapshot = tracks.itemSnapshotList
  return rememberTrackArtworkReady(
    snapshot.placeholdersBefore until snapshot.size - snapshot.placeholdersAfter
  )
}

@Composable
internal fun rememberTrackArtworkReady(loaded: IntRange): State<Boolean> {
  var displayed by remember { mutableStateOf(loaded) }
  val ready = remember(loaded) {
    derivedStateOf {
      val overlaps = displayed.first <= loaded.last && loaded.first <= displayed.last
      displayed.isEmpty() || loaded.isEmpty() || overlaps
    }
  }
  LaunchedEffect(loaded) {
    if (!ready.value) withFrameNanos { }
    displayed = loaded
  }
  return ready
}
