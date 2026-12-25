package com.kelsos.mbrc.feature.library.compose.drilldown

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.kelsos.mbrc.core.common.settings.SortOrder
import com.kelsos.mbrc.core.common.settings.TrackSortField
import com.kelsos.mbrc.core.common.settings.TrackSortPreference
import com.kelsos.mbrc.core.queue.Queue
import com.kelsos.mbrc.core.ui.compose.ActionItem
import com.kelsos.mbrc.core.ui.compose.ListRowPlaceholder
import com.kelsos.mbrc.core.ui.compose.NavigationIconType
import com.kelsos.mbrc.core.ui.compose.PagingListScreen
import com.kelsos.mbrc.core.ui.compose.QueueResultEffect
import com.kelsos.mbrc.core.ui.compose.ScreenScaffold
import com.kelsos.mbrc.feature.library.R
import com.kelsos.mbrc.feature.library.compose.components.TrackListItem
import com.kelsos.mbrc.feature.library.compose.tabs.TrackSortSheet
import com.kelsos.mbrc.feature.library.compose.tabs.rememberTrackArtworkReady
import com.kelsos.mbrc.feature.library.tracks.GenreTracksViewModel
import com.kelsos.mbrc.feature.minicontrol.MiniControl
import org.koin.androidx.compose.koinViewModel

@Composable
fun GenreTracksScreen(
  genreName: String,
  onNavigateBack: () -> Unit,
  onNavigateToPlayer: () -> Unit,
  snackbarHostState: SnackbarHostState,
  modifier: Modifier = Modifier,
  viewModel: GenreTracksViewModel = koinViewModel()
) {
  val tracks = viewModel.tracks.collectAsLazyPagingItems()
  val artworkReady = rememberTrackArtworkReady(tracks)
  val sortPreference by viewModel.sortPreference.collectAsStateWithLifecycle(
    initialValue = TrackSortPreference(TrackSortField.TITLE, SortOrder.ASC)
  )
  var showSortSheet by rememberSaveable { mutableStateOf(false) }

  LaunchedEffect(genreName) {
    viewModel.load(genreName)
  }

  QueueResultEffect(
    queueResults = viewModel.queueResults,
    snackbarHostState = snackbarHostState
  )

  ScreenScaffold(
    title = genreName,
    snackbarHostState = snackbarHostState,
    navigationIcon = NavigationIconType.Back(onNavigateBack),
    actionItems = listOf(
      ActionItem(
        icon = Icons.AutoMirrored.Filled.Sort,
        contentDescription = stringResource(R.string.sort_button_description),
        onClick = { showSortSheet = true }
      )
    ),
    modifier = modifier
  ) { paddingValues ->
    Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
      PagingListScreen(
        items = tracks,
        listId = "genretracks",
        modifier = Modifier.weight(1f),
        emptyMessage = stringResource(R.string.common_empty_no_tracks),
        emptyIcon = Icons.Default.MusicNote,
        key = { it.id },
        placeholder = { ListRowPlaceholder(showSubtitle = true) }
      ) { track ->
        TrackListItem(
          track = track,
          artworkReady = { artworkReady.value },
          onClick = { viewModel.queue(Queue.Default, track) },
          onQueue = { queue -> viewModel.queue(queue, track) }
        )
      }

      MiniControl(
        onNavigateToPlayer = onNavigateToPlayer,
        snackbarHostState = snackbarHostState
      )
    }
  }

  if (showSortSheet) {
    TrackSortSheet(
      preference = sortPreference,
      onSortSelected = viewModel::updateSortPreference,
      onDismiss = { showSortSheet = false }
    )
  }
}
