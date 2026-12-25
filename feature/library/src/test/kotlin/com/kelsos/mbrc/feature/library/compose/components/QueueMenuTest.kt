package com.kelsos.mbrc.feature.library.compose.components

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.kelsos.mbrc.core.data.library.album.Album
import com.kelsos.mbrc.core.data.library.artist.Artist
import com.kelsos.mbrc.core.data.library.genre.Genre
import com.kelsos.mbrc.core.data.library.track.Track
import com.kelsos.mbrc.core.queue.Queue
import com.kelsos.mbrc.core.ui.compose.ListRowPlaceholder
import com.kelsos.mbrc.feature.library.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private val PHONE_CELL = 120.dp

@RunWith(RobolectricTestRunner::class)
class QueueMenuTest {
  @get:Rule
  val composeRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val queued = mutableListOf<Queue>()

  private val play = context.getString(R.string.menu_play)
  private val queueNext = context.getString(R.string.menu_queue_next)
  private val queueLast = context.getString(R.string.menu_queue_last)

  @Test
  fun `one line placeholder matches an artist row with overflow actions`() {
    composeRule.setContent {
      Column {
        ListRowPlaceholder(Modifier.testTag("placeholder"))
        ArtistListItem(Artist("Artist", 1), onClick = {}, onQueue = {}, Modifier.testTag("artist"))
      }
    }

    fun height(tag: String) =
      composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.height

    assertThat(height("placeholder")).isEqualTo(height("artist"))
  }

  @Test
  fun `an artist row offers play, queue next and queue last`() {
    assertThat(
      openMenu {
        ArtistListItem(Artist("Artist", 1), onClick = {}, onQueue = queued::add)
      }
    )
      .containsExactly(play, queueNext, queueLast)
      .inOrder()
  }

  @Test
  fun `an album row offers play, queue next and queue last`() {
    assertThat(openMenu { AlbumListItem(album, onClick = {}, onQueue = queued::add) })
      .containsExactly(play, queueNext, queueLast)
      .inOrder()
  }

  @Test
  fun `a long press on an album grid tile offers play, queue next and queue last`() {
    composeRule.setContent { AlbumGridItem(album, onClick = {}, onQueue = queued::add) }
    composeRule.onNodeWithText(album.album).performTouchInput { longClick() }

    assertThat(menuLabels())
      .containsExactly(play, queueNext, queueLast)
      .inOrder()
  }

  @Test
  fun `the album grid button offers the queue actions without opening or queueing the album`() {
    var opened = 0
    val menu = openMenu { AlbumGridItem(album, onClick = { opened++ }, onQueue = queued::add) }

    assertThat(menu).containsExactly(play, queueNext, queueLast).inOrder()
    assertWithMessage("opening the menu should not browse the album").that(opened).isEqualTo(0)
    assertWithMessage("opening the menu should not queue").that(queued).isEmpty()
  }

  @Test
  fun `picking an action from an album grid tile queues it without opening the album`() {
    var opened = 0
    openMenu { AlbumGridItem(album, onClick = { opened++ }, onQueue = queued::add) }

    composeRule.onNodeWithText(queueLast).performClick()

    assertThat(queued).containsExactly(Queue.Last)
    assertThat(opened).isEqualTo(0)
    assertThat(menuLabels()).isEmpty()
  }

  @Test
  fun `tapping the title or the cover of an album grid tile only opens the album`() {
    var opened = 0
    composeRule.setContent {
      AlbumGridItem(
        album,
        onClick = { opened++ },
        onQueue = queued::add,
        modifier = Modifier.width(PHONE_CELL).testTag("tile")
      )
    }

    composeRule.onNodeWithTag("tile").performTouchInput { click(Offset(centerX, bottom - 10f)) }
    composeRule.onNodeWithTag("tile").performTouchInput { click(center) }

    assertThat(opened).isEqualTo(2)
    assertThat(queued).isEmpty()
    assertThat(menuLabels()).isEmpty()
  }

  @Test
  fun `a long album title leaves the grid button full size inside a phone cell`() {
    composeRule.setContent {
      AlbumGridItem(
        album.copy(album = "A very long album title ".repeat(10)),
        onClick = {},
        onQueue = queued::add,
        modifier = Modifier.width(PHONE_CELL).testTag("tile")
      )
    }

    val button = composeRule.onNodeWithContentDescription(
      context.getString(R.string.menu_overflow_description)
    )
    button.assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
    val tile = composeRule.onNodeWithTag("tile").fetchSemanticsNode().boundsInRoot
    assertThat(button.fetchSemanticsNode().boundsInRoot.right).isAtMost(tile.right)
  }

  @Test
  fun `a genre row offers its albums before the queue actions`() {
    val menu = openMenu {
      GenreListItem(Genre("Jazz", 1), onClick = {}, onQueue = queued::add, onGoToAlbums = {})
    }

    assertThat(menu)
      .containsExactly(context.getString(R.string.menu_go_to_albums), play, queueNext, queueLast)
      .inOrder()
  }

  @Test
  fun `a track row adds the artist and queue all actions`() {
    assertThat(openMenu { TrackListItem(track, onClick = {}, onQueue = queued::add) })
      .containsExactly(
        play,
        queueNext,
        queueLast,
        context.getString(R.string.menu_play_artist),
        context.getString(R.string.menu_play_queue_all)
      )
      .inOrder()
  }

  @Test
  fun `a track row falls back from the artist to the album artist to unknown`() {
    val unknown = context.getString(R.string.unknown_artist)
    val rows = listOf(
      track.copy(albumArtist = "Various") to "Artist",
      track.copy(artist = "", albumArtist = "Various") to "Various",
      track.copy(artist = " ", albumArtist = "Various") to "Various",
      track.copy(artist = "", albumArtist = " ") to unknown
    )
    var row by mutableStateOf(rows.first().first)
    composeRule.setContent { TrackListItem(row, onClick = {}, onQueue = {}, showAlbum = false) }

    for ((next, artist) in rows) {
      row = next
      composeRule.onNodeWithText(artist).assertExists()
    }
  }

  @Test
  fun `picking an action queues it and closes the menu`() {
    openMenu { ArtistListItem(Artist("Artist", 1), onClick = {}, onQueue = queued::add) }

    composeRule.onNodeWithText(queueNext).performClick()

    assertThat(queued).containsExactly(Queue.Next)
    assertWithMessage("the menu should close once an action is picked")
      .that(menuLabels())
      .isEmpty()
  }

  @Test
  fun `going to a genre's albums closes the menu without queueing`() {
    var openedAlbums = false
    openMenu {
      GenreListItem(
        Genre("Jazz", 1),
        onClick = {},
        onQueue = queued::add,
        onGoToAlbums = { openedAlbums = true }
      )
    }

    composeRule.onNodeWithText(context.getString(R.string.menu_go_to_albums)).performClick()

    assertThat(openedAlbums).isTrue()
    assertThat(queued).isEmpty()
    assertThat(menuLabels()).isEmpty()
  }

  private fun openMenu(row: @Composable () -> Unit): List<String> {
    composeRule.setContent { row() }
    composeRule.onNodeWithContentDescription(context.getString(R.string.menu_overflow_description))
      .performClick()
    return menuLabels()
  }

  private fun menuLabels(): List<String> = composeRule
    .onAllNodes(hasAnyAncestor(isPopup()) and hasClickAction())
    .fetchSemanticsNodes()
    .map { node -> node.config[SemanticsProperties.Text].joinToString() }

  private val album = Album(id = 1, artist = "Artist", album = "Album", cover = null)

  private val track = Track(
    artist = "Artist",
    title = "Title",
    src = "C:\\music\\track.mp3",
    trackno = 1,
    disc = 1,
    albumArtist = "Artist",
    album = "Album",
    genre = "Jazz",
    year = "2020",
    id = 1
  )
}
