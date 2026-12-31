package com.volna.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.volna.player.R
import com.volna.player.data.Track
import com.volna.player.player.PlayerViewModel

internal data class MoodCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: Int,
    val colors: List<Color>,
)

internal val PODBOR_MOODS = listOf(
    MoodCard(
        "calm", "Спокойное", "Тихий вечер, без спешки",
        R.drawable.ic_mood_calm,
        listOf(Color(0xFF3E5A63), Color(0xFF5C7C80)),
    ),
    MoodCard(
        "energy", "Бодрое", "Заряжает и поднимает",
        R.drawable.ic_mood_energy,
        listOf(Color(0xFF9C4A24), Color(0xFFC2733C)),
    ),
    MoodCard(
        "sad", "Грустное", "Когда нужно выговориться",
        R.drawable.ic_mood_sad,
        listOf(Color(0xFF3F4A5E), Color(0xFF5D6B82)),
    ),
    MoodCard(
        "love", "Романтика", "Для двоих и для себя",
        R.drawable.ic_favorite,
        listOf(Color(0xFF7E3B4A), Color(0xFFA65A66)),
    ),
    MoodCard(
        "instrumental", "Без слов", "Музыка, которая говорит сама",
        R.drawable.ic_mood_instrumental,
        listOf(Color(0xFF3B5A45), Color(0xFF5E7F62)),
    ),
    MoodCard(
        "night", "Ночное", "Для дороги и тишины",
        R.drawable.ic_mood_night,
        listOf(Color(0xFF2C3648), Color(0xFF44506A)),
    ),
    MoodCard(
        "noise", "Шум", "Море, дождь, лес",
        R.drawable.ic_mood_instrumental,
        listOf(Color(0xFF2B5458), Color(0xFF4C7C78)),
    ),
    MoodCard(
        "horror", "Страшное", "Хоррор и тревожные звуки",
        R.drawable.ic_mood_sad,
        listOf(Color(0xFF3A2A2A), Color(0xFF5B3F3A)),
    ),
    MoodCard(
        "phonk", "Фонк", "Новый и вирусный",
        R.drawable.ic_mood_energy,
        listOf(Color(0xFF5A3A22), Color(0xFF875A2F)),
    ),
)

internal val PODBOR_FEEDS = listOf(
    MoodCard(
        "charts", "Чарты", "то, что слушают",
        R.drawable.ic_trending,
        listOf(Color(0xFF24565C), Color(0xFF3B7A78)),
    ),
    MoodCard(
        "trending", "Тренды", "новое в музыке",
        R.drawable.ic_wave,
        listOf(Color(0xFF6B5322), Color(0xFF9A7A35)),
    ),
)

internal fun podborMoodCard(id: String?): MoodCard? =
    PODBOR_MOODS.firstOrNull { it.id == id }

internal fun podborFeedCard(id: String?): MoodCard? =
    PODBOR_FEEDS.firstOrNull { it.id == id }

@Composable
fun MoodHubScreen(
    onOpenFeed: (String) -> Unit,
    onOpenMood: (String) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(PODBOR_FEEDS, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { item ->
            FeedBanner(item) { onOpenFeed(item.id) }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                "По настроению",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
            )
        }
        items(PODBOR_MOODS, key = { it.id }) { item ->
            MoodCardView(item) { onOpenMood(item.id) }
        }
    }
}

@Composable
private fun FeedBanner(item: MoodCard, onClick: () -> Unit) {
    Surface(
        color = item.colors.first(),
        contentColor = Color(0xFFF7F1E6),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(84.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(item.icon),
                    contentDescription = null,
                    tint = Color(0xFFF7F1E6),
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, color = Color(0xFFF7F1E6))
                Text(
                    item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFF7F1E6).copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                painterResource(R.drawable.ic_next),
                contentDescription = null,
                tint = Color(0xFFF7F1E6).copy(alpha = 0.75f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun MoodCardView(mood: MoodCard, onClick: () -> Unit) {
    Surface(
        color = mood.colors.first(),
        contentColor = Color(0xFFF7F1E6),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(122.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(mood.icon),
                    contentDescription = null,
                    tint = Color(0xFFF7F1E6),
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.fillMaxWidth()) {
                Text(
                    mood.title,
                    color = Color(0xFFF7F1E6),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    mood.subtitle,
                    color = Color(0xFFF7F1E6).copy(alpha = 0.78f),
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
internal fun MoodTracksScreen(vm: PlayerViewModel, mood: MoodCard) {
    val tracksMap by vm.moodTracks.collectAsState()
    val loading by vm.moodLoading.collectAsState()
    val tracks = tracksMap[mood.id].orEmpty()
    val isLoading = mood.id in loading
    LaunchedEffect(mood.id) { vm.loadMood(mood.id) }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = isLoading && tracks.isNotEmpty(),
            onRefresh = { vm.loadMood(mood.id, force = true) },
            state = rememberPullToRefreshState(),
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(Modifier.fillMaxSize()) {
                when {
                    isLoading && tracks.isEmpty() -> item {
                        Box(Modifier.fillParentMaxSize(), Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    tracks.isEmpty() -> item {
                        Column(
                            Modifier.fillParentMaxSize().padding(horizontal = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                "Пока ничего не нашлось для этого настроения",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Потяни вниз, чтобы обновить",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    else -> {
                        item {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${tracks.size} треков",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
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
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f),
                            )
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
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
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
        if (track.durationMs > 0) {
            Text(
                formatTime(track.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
