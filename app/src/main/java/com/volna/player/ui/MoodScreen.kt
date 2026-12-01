package com.volna.player.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.graphics.Brush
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
    MoodCard(
        "noise", "Шум", "Море, дождь, лес",
        R.drawable.ic_mood_instrumental,
        listOf(Color(0xFF2E5E63), Color(0xFF6FA8A3)),
    ),
    MoodCard(
        "horror", "Страшное", "Хоррор и тревожные звуки",
        R.drawable.ic_mood_sad,
        listOf(Color(0xFF3A2436), Color(0xFF7A3B5C)),
    ),
    MoodCard(
        "phonk", "Фонк", "Новый и вирусный",
        R.drawable.ic_mood_energy,
        listOf(Color(0xFF5B2E88), Color(0xFF9B6BD6)),
    ),
)

internal val PODBOR_FEEDS = listOf(
    MoodCard(
        "charts", "Чарты", "то, что слушают",
        R.drawable.ic_trending,
        listOf(Color(0xFF1F6F78), Color(0xFF56A7A5)),
    ),
    MoodCard(
        "trending", "Тренды", "новое в музыке",
        R.drawable.ic_wave,
        listOf(Color(0xFF8A6A1F), Color(0xFFD6B25A)),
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
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(PODBOR_FEEDS, key = { it.id }) { item ->
            MoodCardView(item) { onOpenFeed(item.id) }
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
