package com.kelsos.mbrc.ui

import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.kelsos.mbrc.R
import com.kelsos.mbrc.core.data.library.track.TrackRepository
import com.kelsos.mbrc.feature.content.playlists.compose.PlaylistScreen
import com.kelsos.mbrc.feature.content.radio.compose.RadioScreen
import com.kelsos.mbrc.feature.library.albums.AlbumInfo
import com.kelsos.mbrc.feature.library.compose.LibraryScreen
import com.kelsos.mbrc.feature.library.compose.drilldown.AlbumTracksScreen
import com.kelsos.mbrc.feature.library.compose.drilldown.ArtistAlbumsScreen
import com.kelsos.mbrc.feature.library.compose.drilldown.GenreAlbumsScreen
import com.kelsos.mbrc.feature.library.compose.drilldown.GenreArtistsScreen
import com.kelsos.mbrc.feature.library.compose.drilldown.GenreTracksScreen
import com.kelsos.mbrc.feature.misc.help.compose.HelpFeedbackScreen
import com.kelsos.mbrc.feature.playback.nowplaying.compose.NowPlayingScreen
import com.kelsos.mbrc.feature.playback.player.compose.PlayerScreen
import com.kelsos.mbrc.feature.settings.compose.AppLicenseScreen
import com.kelsos.mbrc.feature.settings.compose.ConnectionManagerScreen
import com.kelsos.mbrc.feature.settings.compose.LicensesScreen
import com.kelsos.mbrc.feature.settings.compose.SettingsScreen
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * Main navigation graph for the MusicBee Remote app.
 * Defines all screen destinations and their navigation arguments.
 */
@Composable
fun AppNavGraph(
  navController: NavHostController,
  snackbarHostState: SnackbarHostState,
  startDestination: String = Screen.Home.route,
  onOpenDrawer: () -> Unit = {}
) {
  NavHost(
    navController = navController,
    startDestination = startDestination
  ) {
    // Main screens accessible from drawer
    composable(Screen.Home.route) { entry ->
      PlayerScreen(
        onNavigateToNowPlaying = {
          navController.navigateFrom(entry, Screen.NowPlayingList.route)
        },
        onNavigateToAlbum = { album, artist ->
          navController.navigateFrom(
            entry,
            Screen.AlbumTracks(0, album, artist).route
          )
        },
        onNavigateToArtist = { artist ->
          navController.navigateFrom(entry, Screen.ArtistAlbums(0, artist).route)
        },
        snackbarHostState = snackbarHostState,
        onOpenDrawer = onOpenDrawer
      )
    }

    composable(Screen.Library.route) { entry ->
      LibraryScreen(
        onOpenDrawer = onOpenDrawer,
        onNavigateToGenreArtists = { genre ->
          navController.navigateFrom(entry, Screen.GenreArtists(genre.id, genre.genre).route)
        },
        onNavigateToGenreAlbums = { genre ->
          navController.navigateFrom(entry, Screen.GenreAlbums(genre.id, genre.genre).route)
        },
        onNavigateToGenreTracks = { genre ->
          navController.navigateFrom(entry, Screen.GenreTracks(genre.genre).route)
        },
        onNavigateToArtistAlbums = { artist ->
          navController.navigateFrom(entry, Screen.ArtistAlbums(artist.id, artist.artist).route)
        },
        onNavigateToAlbumTracks = { album ->
          navController.navigateFrom(
            entry,
            Screen.AlbumTracks(album.id, album.album, album.artist).route
          )
        },
        onNavigateToPlayer = { navController.navigateFrom(entry, Screen.Home.route) },
        snackbarHostState = snackbarHostState
      )
    }

    composable(Screen.Playlists.route) { entry ->
      PlaylistScreen(
        onNavigateToPlayer = { navController.navigateFrom(entry, Screen.Home.route) },
        snackbarHostState = snackbarHostState,
        onOpenDrawer = onOpenDrawer
      )
    }

    composable(Screen.Radio.route) { entry ->
      RadioScreen(
        onNavigateToPlayer = { navController.navigateFrom(entry, Screen.Home.route) },
        snackbarHostState = snackbarHostState,
        onOpenDrawer = onOpenDrawer
      )
    }

    composable(Screen.Settings.route) { entry ->
      SettingsScreen(
        snackbarHostState = snackbarHostState,
        onOpenDrawer = onOpenDrawer,
        onNavigateToLicenses = { navController.navigateFrom(entry, Screen.Licenses.route) },
        onNavigateToAppLicense = { navController.navigateFrom(entry, Screen.AppLicense.route) }
      )
    }

    composable(Screen.Licenses.route) { entry ->
      LicensesScreen(onNavigateBack = { navController.popFrom(entry) })
    }

    composable(Screen.AppLicense.route) { entry ->
      AppLicenseScreen(onNavigateBack = { navController.popFrom(entry) })
    }

    composable(Screen.Help.route) {
      HelpFeedbackScreen(
        snackbarHostState = snackbarHostState,
        onOpenDrawer = onOpenDrawer
      )
    }

    // Detail screens with arguments
    composable(
      route = Screen.AlbumTracks.ROUTE,
      arguments = listOf(
        navArgument("albumId") { type = NavType.LongType },
        navArgument("album") { type = NavType.StringType },
        navArgument("artist") { type = NavType.StringType }
      )
    ) { backStackEntry ->
      val album = backStackEntry.arguments?.getString("album").orEmpty()
      val artist = backStackEntry.arguments?.getString("artist").orEmpty()
      val albumInfo = AlbumInfo(album = album, artist = artist, cover = null)
      AlbumTracksScreen(
        albumInfo = albumInfo,
        onNavigateBack = { navController.popFrom(backStackEntry) },
        onNavigateToPlayer = { navController.navigateFrom(backStackEntry, Screen.Home.route) },
        snackbarHostState = snackbarHostState
      )
    }

    composable(
      route = Screen.ArtistAlbums.ROUTE,
      arguments = listOf(
        navArgument("artistId") { type = NavType.LongType },
        navArgument("artistName") { type = NavType.StringType }
      )
    ) { backStackEntry ->
      val artistName = backStackEntry.arguments?.getString("artistName").orEmpty()
      ArtistAlbumsScreen(
        artistName = artistName,
        onNavigateBack = { navController.popFrom(backStackEntry) },
        onNavigateToAlbumTracks = { album ->
          navController.navigateFrom(
            backStackEntry,
            Screen.AlbumTracks(album.id, album.album, album.artist).route
          )
        },
        onNavigateToPlayer = { navController.navigateFrom(backStackEntry, Screen.Home.route) },
        snackbarHostState = snackbarHostState
      )
    }

    composable(
      route = Screen.GenreArtists.ROUTE,
      arguments = listOf(
        navArgument("genreId") { type = NavType.LongType },
        navArgument("genreName") { type = NavType.StringType }
      )
    ) { backStackEntry ->
      val genreId = backStackEntry.arguments?.getLong("genreId") ?: 0L
      val genreName = backStackEntry.arguments?.getString("genreName").orEmpty()
      GenreArtistsScreen(
        genreId = genreId,
        genreName = genreName,
        onNavigateBack = { navController.popFrom(backStackEntry) },
        onNavigateToArtistAlbums = { artist ->
          navController.navigateFrom(
            backStackEntry,
            Screen.ArtistAlbums(artist.id, artist.artist).route
          )
        },
        onNavigateToPlayer = { navController.navigateFrom(backStackEntry, Screen.Home.route) },
        snackbarHostState = snackbarHostState
      )
    }

    composable(
      route = Screen.GenreAlbums.ROUTE,
      arguments = listOf(
        navArgument("genreId") { type = NavType.LongType },
        navArgument("genreName") { type = NavType.StringType }
      )
    ) { backStackEntry ->
      val genreId = backStackEntry.arguments?.getLong("genreId") ?: 0L
      val genreName = backStackEntry.arguments?.getString("genreName").orEmpty()
      GenreAlbumsScreen(
        genreId = genreId,
        genreName = genreName,
        onNavigateBack = { navController.popFrom(backStackEntry) },
        onNavigateToAlbumTracks = { album ->
          navController.navigateFrom(
            backStackEntry,
            Screen.AlbumTracks(album.id, album.album, album.artist).route
          )
        },
        onNavigateToPlayer = { navController.navigateFrom(backStackEntry, Screen.Home.route) },
        snackbarHostState = snackbarHostState
      )
    }

    composable(
      route = Screen.GenreTracks.ROUTE,
      arguments = listOf(navArgument("genreName") { type = NavType.StringType })
    ) { backStackEntry ->
      GenreTracksScreen(
        genreName = backStackEntry.arguments?.getString("genreName").orEmpty(),
        onNavigateBack = { navController.popFrom(backStackEntry) },
        onNavigateToPlayer = { navController.navigateFrom(backStackEntry, Screen.Home.route) },
        snackbarHostState = snackbarHostState
      )
    }

    composable(Screen.NowPlayingList.route) { entry ->
      val trackRepository: TrackRepository = koinInject()
      val scope = rememberCoroutineScope()
      val trackNotFoundMessage = stringResource(R.string.navigation_track_not_in_library)

      NowPlayingScreen(
        onOpenDrawer = onOpenDrawer,
        onNavigateToPlayer = { navController.navigateFrom(entry, Screen.Home.route) },
        onNavigateToAlbum = { path ->
          // The repository lookup runs before the navigate, so this one can resolve long after
          // the tap. The guard inside navigateFrom is what keeps it from landing mid-gesture.
          scope.launch {
            val track = trackRepository.getByPath(path)
            if (track != null && track.album.isNotBlank()) {
              navController.navigateFrom(
                entry,
                Screen.AlbumTracks(0, track.album, track.albumArtist.ifBlank { track.artist }).route
              )
            } else {
              snackbarHostState.showSnackbar(trackNotFoundMessage)
            }
          }
        },
        onNavigateToArtist = { artist ->
          navController.navigateFrom(entry, Screen.ArtistAlbums(0, artist).route)
        },
        snackbarHostState = snackbarHostState
      )
    }

    composable(Screen.ConnectionManager.route) {
      ConnectionManagerScreen(
        snackbarHostState = snackbarHostState,
        onOpenDrawer = onOpenDrawer
      )
    }
  }
}

/**
 * Type-safe navigation destinations using sealed classes.
 * This ensures compile-time safety for navigation and makes refactoring easier.
 */
sealed class Screen(val route: String) {
  // Main screens (drawer items)
  data object Home : Screen("home")
  data object Library : Screen("library")
  data object Playlists : Screen("playlists")
  data object Radio : Screen("radio")
  data object Settings : Screen("settings")
  data object Help : Screen("help")

  // Screens without arguments
  data object NowPlayingList : Screen("now_playing_list")
  data object ConnectionManager : Screen("connection_manager")
  data object Licenses : Screen("licenses")
  data object AppLicense : Screen("app_license")

  // Detail screens with arguments (using companion objects for route templates)
  data class AlbumTracks(val albumId: Long, val album: String, val artist: String) :
    Screen("album_tracks/$albumId/${Uri.encode(album)}/${Uri.encode(artist)}") {
    companion object {
      const val ROUTE = "album_tracks/{albumId}/{album}/{artist}"
    }
  }

  data class ArtistAlbums(val artistId: Long, val artistName: String) :
    Screen("artist_albums/$artistId/${Uri.encode(artistName)}") {
    companion object {
      const val ROUTE = "artist_albums/{artistId}/{artistName}"
    }
  }

  data class GenreArtists(val genreId: Long, val genreName: String) :
    Screen("genre_artists/$genreId/${Uri.encode(genreName)}") {
    companion object {
      const val ROUTE = "genre_artists/{genreId}/{genreName}"
    }
  }

  data class GenreAlbums(val genreId: Long, val genreName: String) :
    Screen("genre_albums/$genreId/${Uri.encode(genreName)}") {
    companion object {
      const val ROUTE = "genre_albums/{genreId}/{genreName}"
    }
  }

  data class GenreTracks(val genreName: String) :
    Screen("genre_tracks/${Uri.encode(genreName)}") {
    companion object {
      const val ROUTE = "genre_tracks/{genreName}"
    }
  }
}

/**
 * Drawer navigation items for easy iteration.
 */
val drawerScreens = listOf(
  Screen.Home,
  Screen.Library,
  Screen.Playlists,
  Screen.Radio,
  Screen.Settings,
  Screen.Help
)
