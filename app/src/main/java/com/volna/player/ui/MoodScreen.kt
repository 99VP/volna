package com.volna.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.volna.player.R
import com.volna.player.data.Track
import com.volna.player.player.PlayerViewModel

private data class MoodCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: Int,
    val colors: List<Color>,
)

private val MOODS = listOf(
    MoodCard(
        "calm", "Спокойное", "Тихий вечер, без спешки",
        R.drawable.ic_mood_calm,
        listOf(Color(0xFF4E6E8E), Color(0xFF7B9CB8)),
    ),
    MoodCard(
        "energy", "Бодрое", "Заряжает и поднимает",
        R.drawable.ic_mood_energy,
        listOf(Color(0xFFC25A2E), Color(0xFFE59B5B)),
    ),
    MoodCard(
        "sad", "Грустное", "Когда нужно выговориться",
        R.drawable.ic_mood_sad,
        listOf(Color(0xFF4B527E), Color(0xFF7A82B8)),
    ),
    MoodCard(
        "love", "Романтика", "Для двоих и для себя",
        R.drawable.ic_favorite,
        listOf(Color(0xFF9E4B67), Color(0xFFD98BA5)),
    ),
    MoodCard(
        "instrumental", "Без слов", "Музыка, которая говорит сама",
        R.drawable.ic_mood_instrumental,
        listOf(Color(0xFF3F6B58), Color(0xFF7FAE96)),
    ),
    MoodCard(
        "night", "Ночное", "Для дороги и тишины",
        R.drawable.ic_mood_night,
        listOf(Color(0xFF3B3557), Color(0xFF6A618F)),
    ),
)

private val FEEDS = listOf(
    MoodCard(
        "charts", "Чарты", "то, что слушают",
        R.drawable.ic_trending,
        listOf(Color(0xFF3D5A80), Color(0xFF6D8FB5)),
    ),
    MoodCard(
        "trending", "Тренды", "новое в музыке",
        R.drawable.ic_wave,
        listOf(Color(0xFFB05A32), Color(0xFFD9925E)),
    ),
)

@Composable
fun MoodHubScreen(vm: PlayerViewModel, onOpenFeed: (String) -> Unit) {
    var selected by remember { mutableStateOf<MoodCard?>(null) }
    if (selected != null) {
        BackHandler { selected = null }
    }
    val mood = selected
    if (mood != null) {
        MoodTracksScreen(vm, mood, onBack = { selected = null })
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(FEEDS, key = { it.id }) { item ->
            MoodCardView(item) { onOpenFeed(item.id) }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                "По настроению",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
            )
        }
        items(MOODS, key = { it.id }) { item ->
            MoodCardView(item) { selected = item }
        }
    }
}

@Composable
private fun MoodCardView(mood: MoodCard, onClick: () -> Unit) {
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(138.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(mood.colors))
                .padding(14.dp),
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(mood.icon),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(),
            ) {
                Text(
                    mood.title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    mood.subtitle,
                    color = Color.White.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoodTracksScreen(vm: PlayerViewModel, mood: MoodCard, onBack: () -> Unit) {
    val tracksMap by vm.moodTracks.collectAsState()
    val loading by vm.moodLoading.collectAsState()
    val tracks = tracksMap[mood.id].orEmpty()
    val isLoading = mood.id in loading
    LaunchedEffect(mood.id) { vm.loadMood(mood.id) }
    BackHandler { onBack() }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                }
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(mood.colors)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(mood.icon),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(mood.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        mood.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { vm.loadMood(mood.id, force = true) }, enabled = !isLoading) {
                    Icon(
                        painterResource(R.drawable.ic_refresh),
                        contentDescription = "Обновить",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            PullToRefreshBox(
                isRefreshing = isLoading,
                onRefresh = { vm.loadMood(mood.id, force = true) },
                state = rememberPullToRefreshState(),
                modifier = Modifier.weight(1f),
            ) {
                when {
                    isLoading && tracks.isEmpty() -> Box(Modifier.fillMaxSize())
                    tracks.isEmpty() -> Column(
                        Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            "Пока не нашёл треки под это настроение",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        IconButton(onClick = { vm.loadMood(mood.id, force = true) }) {
                            Icon(
                                painterResource(R.drawable.ic_refresh),
                                contentDescription = "Обновить",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        item {
                            Row(
                                Modifier.padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = { vm.playTracks(tracks, 0) }) {
                                    Icon(
                                        painterResource(R.drawable.ic_play),
                                        contentDescription = "Играть все",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        itemsIndexed(tracks) { index, track ->
                            MoodTrackRow(track) { vm.playTracks(tracks, index) }
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoodTrackRow(track: Track, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VolnaArtwork(
            model = track.artworkUri,
            isLocal = track.isLocal,
            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
            if (track.subtitle.isNotBlank()) {
                Text(
                    track.subtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            painterResource(R.drawable.ic_play),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
    }
}
