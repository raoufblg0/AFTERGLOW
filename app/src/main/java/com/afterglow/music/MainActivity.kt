package com.afterglow.music

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val Night = Color(0xFF090909)
private val Panel = Color(0xFF181513)
private val Orange = Color(0xFFFF6A2A)
private val Muted = Color(0xFFAAA29D)

private data class MusicTrack(
    val key: String,
    val title: String,
    val artist: String,
    val playbackUri: String,
    val artwork: String? = null,
    val online: Boolean = false
)

private data class PlaylistTrack(
    val key: String,
    val title: String,
    val artist: String,
    val playbackUri: String,
    val artwork: String?,
    val online: Boolean
) {
    fun toMusicTrack() = MusicTrack(key, title, artist, playbackUri, artwork, online)
}

class MainActivity : ComponentActivity() {
    private var player: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        player = ExoPlayer.Builder(this).build()
        setContent { AfterglowApp() }
    }

    @Composable
    private fun AfterglowApp() {
        val prefs = remember { getSharedPreferences("afterglow_data", MODE_PRIVATE) }
        val scope = rememberCoroutineScope()
        var localSongs by remember { mutableStateOf(emptyList<MusicTrack>()) }
        var onlineSongs by remember { mutableStateOf(emptyList<MusicTrack>()) }
        var current by remember { mutableStateOf<MusicTrack?>(null) }
        var playing by remember { mutableStateOf(false) }
        var favorites by remember {
            mutableStateOf(loadFavorites(prefs.getString("favorites", "[]") ?: "[]"))
        }
        var playlists by remember { mutableStateOf(loadPlaylists(prefs.getString("playlists", "[]") ?: "[]")) }
        var selectedPlaylist by remember { mutableStateOf<String?>(null) }
        var tab by remember { mutableStateOf("Home") }
        var query by remember { mutableStateOf("") }
        var searchError by remember { mutableStateOf<String?>(null) }
        var loadingOnline by remember { mutableStateOf(false) }
        var addTrack by remember { mutableStateOf<MusicTrack?>(null) }
        var newPlaylistName by remember { mutableStateOf("") }

        val permission = if (Build.VERSION.SDK_INT >= 33)
            Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

        fun loadSongs() {
            val list = mutableListOf<MusicTrack>()
            val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST)
            contentResolver.query(
                collection, projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    list += MusicTrack(
                        key = "local_$id",
                        title = cursor.getString(titleCol) ?: "Unknown title",
                        artist = cursor.getString(artistCol) ?: "Unknown artist",
                        playbackUri = ContentUris.withAppendedId(collection, id).toString()
                    )
                }
            }
            localSongs = list
        }

        val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) loadSongs()
        }

        LaunchedEffect(Unit) {
            if (ContextCompat.checkSelfPermission(this@MainActivity, permission) == PackageManager.PERMISSION_GRANTED) loadSongs()
            else permissionLauncher.launch(permission)
        }

        LaunchedEffect(tab, query) {
            if (tab == "Online" && query.isNotBlank()) {
                delay(450)
                loadingOnline = true
                searchError = null
                try {
                    onlineSongs = AudiusApi.searchTracks(query).map { track ->
                        MusicTrack(
                            key = "audius_${track.id}", title = track.title, artist = track.artist,
                            playbackUri = AudiusApi.streamUrl(track.id), artwork = track.artworkUrl, online = true
                        )
                    }
                } catch (e: Exception) {
                    onlineSongs = emptyList()
                    searchError = "Couldn't reach Audius. Check your internet connection and try again."
                } finally {
                    loadingOnline = false
                }
            } else if (tab == "Online") {
                onlineSongs = emptyList()
                searchError = null
            }
        }

        fun saveFavorites(updated: Map<String, MusicTrack>) {
            favorites = updated
            prefs.edit().putString("favorites", encodeFavorites(updated)).apply()
        }

        fun savePlaylists(updated: Map<String, List<PlaylistTrack>>) {
            playlists = updated
            prefs.edit().putString("playlists", encodePlaylists(updated)).apply()
        }

        fun play(track: MusicTrack) {
            current = track
            player?.setMediaItem(MediaItem.fromUri(track.playbackUri))
            player?.prepare()
            player?.play()
            playing = true
        }

        val allTracks = localSongs + onlineSongs
        val visibleTracks = when (tab) {
            "Songs" -> localSongs
            "Online" -> onlineSongs
            "Favorites" -> favorites.values.toList()
            "Playlist" -> selectedPlaylist?.let { name -> playlists[name].orEmpty().map { it.toMusicTrack() } }.orEmpty()
            else -> localSongs
        }.filter { it.title.contains(query, true) || it.artist.contains(query, true) }

        MaterialTheme(colorScheme = darkColorScheme(background = Night, surface = Panel, primary = Orange, onBackground = Color.White, onSurface = Color.White)) {
            Column(Modifier.fillMaxSize().background(Night).padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(24.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("AFTERGLOW", color = Orange, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                        Text("YOUR MUSIC. YOUR NIGHT.", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
                    }
                    Text("🌙", fontSize = 27.sp)
                }
                Spacer(Modifier.height(18.dp))
                Text(if (tab == "Online") "Discover something new." else "Feel the night.", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Text("Your sound. Your world.", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(if (tab == "Online") "Search Audius tracks" else "Search your music", color = Muted) },
                    singleLine = true, shape = RoundedCornerShape(15.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Orange, unfocusedBorderColor = Panel, focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("Home", "Songs", "Online", "Favorites", "Playlists").forEach { item ->
                        FilterChip(
                            selected = tab == item || (item == "Playlists" && tab == "Playlist"),
                            onClick = { tab = if (item == "Playlists") "Playlists" else item; selectedPlaylist = null },
                            label = { Text(item, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Orange, selectedLabelColor = Color.Black)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))

                if (tab == "Playlists") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("YOUR PLAYLISTS", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { addTrack = MusicTrack("__create__", "", "", "") }) { Icon(Icons.Default.Add, null, tint = Orange); Text("New", color = Orange) }
                    }
                    if (playlists.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text("No playlists yet. Create one to get started.", color = Muted)
                        }
                    } else {
                        LazyColumn(Modifier.weight(1f)) {
                            items(playlists.keys.toList()) { name ->
                                Row(Modifier.fillMaxWidth().clickable { selectedPlaylist = name; tab = "Playlist" }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.QueueMusic, null, tint = Orange, modifier = Modifier.size(30.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(name, fontWeight = FontWeight.SemiBold)
                                        Text("${playlists[name]?.size ?: 0} tracks", color = Muted, fontSize = 12.sp)
                                    }
                                    Text("›", color = Muted, fontSize = 24.sp)
                                }
                                HorizontalDivider(color = Panel)
                            }
                        }
                    }
                } else {
                    if (tab == "Playlist") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { tab = "Playlists"; selectedPlaylist = null }) { Text("‹ Playlists", color = Orange) }
                            Text(selectedPlaylist ?: "Playlist", fontWeight = FontWeight.Bold)
                        }
                    }
                    when {
                        tab == "Online" && loadingOnline -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Orange) }
                        tab == "Online" && searchError != null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text(searchError!!, color = Muted) }
                        tab == "Online" && query.isBlank() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Search Audius to discover available tracks.", color = Muted) }
                        visibleTracks.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("♫", color = Orange, fontSize = 48.sp)
                                Text(if (tab == "Favorites") "No favorites yet" else "Your music is waiting", fontWeight = FontWeight.Bold)
                                Text(if (tab == "Online") "Try another search." else "Allow audio access and add music to your phone.", color = Muted, fontSize = 12.sp)
                                if (tab != "Online" && tab != "Favorites") Button(onClick = { permissionLauncher.launch(permission) }) { Text("Allow music access") }
                            }
                        }
                        else -> {
                            Text("${visibleTracks.size} TRACKS", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
                            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 6.dp)) {
                                items(visibleTracks, key = { it.key }) { track ->
                                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(48.dp).background(Panel, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                            if (track.artwork != null) AsyncImage(model = track.artwork, contentDescription = "Album artwork", modifier = Modifier.fillMaxSize())
                                            else Text("♫", color = Orange, fontSize = 22.sp)
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f).clickable { play(track) }) {
                                            Text(track.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(track.artist + if (track.online) " • Audius" else "", color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        IconButton(onClick = { saveFavorites(if (track.key in favorites) favorites - track.key else favorites + (track.key to track)) }) {
                                            Icon(if (track.key in favorites) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favorite", tint = if (track.key in favorites) Orange else Muted)
                                        }
                                        IconButton(onClick = { addTrack = track }) { Icon(Icons.Default.Add, "Add to playlist", tint = Muted) }
                                    }
                                }
                            }
                        }
                    }
                }

                current?.let { track ->
                    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(15.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).background(Color(0xFF342018), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                            if (track.artwork != null) AsyncImage(model = track.artwork, contentDescription = null, modifier = Modifier.fillMaxSize()) else Text("♫", color = Orange, fontSize = 21.sp)
                        }
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text(track.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { player?.seekToPreviousMediaItem() }) { Icon(Icons.Default.SkipPrevious, null) }
                        IconButton(onClick = { if (player?.isPlaying == true) { player?.pause(); playing = false } else { player?.play(); playing = true } }) {
                            Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Orange)
                        }
                        IconButton(onClick = { player?.seekToNextMediaItem() }) { Icon(Icons.Default.SkipNext, null) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("AFTERGLOW  •  MADE FOR THE NIGHT", color = Muted, fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(10.dp))
            }

            addTrack?.let { track ->
                var draftName by remember { mutableStateOf("") }
                AlertDialog(
                    onDismissRequest = { addTrack = null },
                    title = { Text(if (track.key == "__create__") "Create playlist" else "Add to playlist") },
                    text = {
                        Column {
                            if (track.key != "__create__") {
                                if (playlists.isEmpty()) Text("Create your first playlist below.", color = Muted)
                                playlists.keys.forEach { name ->
                                    TextButton(onClick = {
                                        val item = PlaylistTrack(track.key, track.title, track.artist, track.playbackUri, track.artwork, track.online)
                                        val updated = playlists.toMutableMap()
                                        updated[name] = (updated[name].orEmpty() + item).distinctBy { it.key }
                                        savePlaylists(updated)
                                        addTrack = null
                                    }) { Text("＋  $name", color = Color.White) }
                                }
                            }
                            OutlinedTextField(value = draftName, onValueChange = { draftName = it }, label = { Text("New playlist name") }, singleLine = true)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val name = draftName.trim()
                            if (name.isNotEmpty()) {
                                val updated = playlists.toMutableMap()
                                val entries = updated[name].orEmpty().toMutableList()
                                if (track.key != "__create__") entries.add(PlaylistTrack(track.key, track.title, track.artist, track.playbackUri, track.artwork, track.online))
                                updated[name] = entries.distinctBy { it.key }
                                savePlaylists(updated)
                                tab = "Playlists"
                            }
                            addTrack = null
                        }) { Text("Save", color = Orange) }
                    },
                    dismissButton = { TextButton(onClick = { addTrack = null }) { Text("Cancel") } },
                    containerColor = Panel,
                    titleContentColor = Color.White,
                    textContentColor = Color.White
                )
            }
        }
    }

    private fun loadFavorites(raw: String): Map<String, MusicTrack> {
        return try {
            val array = JSONArray(raw)
            buildMap {
                for (i in 0 until array.length()) {
                    val t = array.getJSONObject(i)
                    val track = MusicTrack(
                        t.getString("key"), t.getString("title"), t.getString("artist"),
                        t.getString("uri"), t.optString("artwork").takeIf { it.isNotBlank() && it != "null" },
                        t.optBoolean("online")
                    )
                    put(track.key, track)
                }
            }
        } catch (_: Exception) { emptyMap() }
    }

    private fun encodeFavorites(favorites: Map<String, MusicTrack>): String {
        val array = JSONArray()
        favorites.values.forEach { t ->
            array.put(JSONObject().put("key", t.key).put("title", t.title).put("artist", t.artist)
                .put("uri", t.playbackUri).put("artwork", t.artwork).put("online", t.online))
        }
        return array.toString()
    }

    private fun loadPlaylists(raw: String): Map<String, List<PlaylistTrack>> {
        return try {
            val root = JSONArray(raw)
            buildMap {
                for (i in 0 until root.length()) {
                    val obj = root.getJSONObject(i)
                    val name = obj.getString("name")
                    val tracksJson = obj.optJSONArray("tracks") ?: JSONArray()
                    val tracks = mutableListOf<PlaylistTrack>()
                    for (j in 0 until tracksJson.length()) {
                        val t = tracksJson.getJSONObject(j)
                        tracks += PlaylistTrack(t.getString("key"), t.getString("title"), t.getString("artist"), t.getString("uri"), t.optString("artwork").takeIf { it.isNotBlank() && it != "null" }, t.optBoolean("online"))
                    }
                    put(name, tracks)
                }
            }
        } catch (_: Exception) { emptyMap() }
    }

    private fun encodePlaylists(playlists: Map<String, List<PlaylistTrack>>): String {
        val root = JSONArray()
        playlists.forEach { (name, tracks) ->
            val obj = JSONObject().put("name", name)
            val array = JSONArray()
            tracks.forEach { t ->
                array.put(JSONObject().put("key", t.key).put("title", t.title).put("artist", t.artist).put("uri", t.playbackUri).put("artwork", t.artwork).put("online", t.online))
            }
            obj.put("tracks", array)
            root.put(obj)
        }
        return root.toString()
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }
}
