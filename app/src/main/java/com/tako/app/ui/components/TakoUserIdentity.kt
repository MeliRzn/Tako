package com.tako.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.tako.app.BuildConfig
import org.json.JSONObject
import java.net.URI

/** Central, privacy-safe user profile model. Null/missing properties remain unknown rather than false. */
data class TakoUserProfile(
    val id: String = "",
    val name: String = "",
    val username: String = "",
    val founder: Boolean = false,
    val verified: Boolean = false,
    val founderIcon: String? = null,
    val verifiedIcon: String? = null,
    val followersCount: Long? = null,
    val followingCount: Long? = null,
    val avatar: String? = null,
    val banner: String? = null,
    val accent: String? = null,
    val status: String? = null,
    val pronouns: String? = null,
    val website: String? = null
) {
    fun mergePartial(partial: JSONObject): TakoUserProfile = copy(
        id = partial.optString("id").takeIf(String::isNotBlank) ?: id,
        name = partial.optString("name").takeIf(String::isNotBlank) ?: name,
        username = partial.optString("handle").takeIf(String::isNotBlank) ?: username,
        founder = if (partial.has("founder") && !partial.isNull("founder")) partial.optBoolean("founder") else founder,
        verified = if (partial.has("verified") && !partial.isNull("verified")) partial.optBoolean("verified") else verified,
        founderIcon = partial.optString("founder_icon").takeIf(String::isNotBlank) ?: founderIcon,
        verifiedIcon = partial.optString("verified_icon").takeIf(String::isNotBlank) ?: verifiedIcon,
        followersCount = if (partial.has("followers_count") && !partial.isNull("followers_count")) partial.optLong("followers_count") else followersCount,
        followingCount = if (partial.has("following_count") && !partial.isNull("following_count")) partial.optLong("following_count") else followingCount,
        avatar = partial.optString("avatar").takeIf(String::isNotBlank) ?: avatar,
        banner = partial.optString("banner").takeIf(String::isNotBlank) ?: banner,
        accent = partial.optString("accent").takeIf(String::isNotBlank) ?: accent,
        status = partial.optString("status").takeIf(String::isNotBlank) ?: status,
        pronouns = partial.optString("pronouns").takeIf(String::isNotBlank) ?: pronouns,
        website = partial.optString("website").takeIf(String::isNotBlank) ?: website
    )

    companion object {
        fun fromJson(json: JSONObject): TakoUserProfile = TakoUserProfile().mergePartial(json)
    }
}

/** Joins relative API references to the configured origin exactly once; never attaches auth headers. */
fun resolveTakoResource(reference: String?, fallback: String? = null): String? {
    val path = reference?.trim()?.takeIf(String::isNotEmpty) ?: fallback?.trim()?.takeIf(String::isNotEmpty) ?: return null
    if (path.startsWith("https://", true)) {
        return runCatching {
            val uri = URI(path)
            path.takeIf { uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.userInfo == null }
        }.getOrNull()
    }
    if (!path.startsWith('/')) return null
    return BuildConfig.API_BASE_URL.trimEnd('/') + path
}

private enum class OfficialBadge(val title: String, val description: String) {
    FOUNDER("Fundador do Tako", "Esta conta pertence a um dos fundadores oficiais do Tako."),
    INFLUENCE("Conta verificada por influência", "Esta conta alcançou a marca de 100 mil seguidores no Tako.")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TakoUserIdentity(
    profile: TakoUserProfile,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 16.sp,
    badgeSize: androidx.compose.ui.unit.Dp = 17.dp,
    color: Color = MaterialTheme.colorScheme.onSurface,
    showUsername: Boolean = false,
    clickable: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    var selectedBadge by remember(profile.id) { mutableStateOf<OfficialBadge?>(null) }
    Column(modifier = modifier.then(if (clickable && onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = profile.name.ifBlank { profile.username.ifBlank { "Usuário" } },
                // Keep badges immediately after the name instead of pinning them to the row's far edge.
                modifier = Modifier.widthIn(max = 250.dp),
                color = color,
                fontSize = fontSize,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (profile.founder) {
                OfficialBadgeImage(profile.founderIcon, "/v1/badges/founder.png", badgeSize, "Fundador do Tako") {
                    selectedBadge = OfficialBadge.FOUNDER
                }
            }
            if (profile.verified) {
                OfficialBadgeImage(profile.verifiedIcon, "/v1/badges/verified.png", badgeSize, "Conta verificada por influência") {
                    selectedBadge = OfficialBadge.INFLUENCE
                }
            }
        }
        if (showUsername && profile.username.isNotBlank()) {
            Text("@${profile.username}", color = color.copy(alpha = 0.68f), fontSize = (fontSize.value - 2).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    selectedBadge?.let { badge ->
        ModalBottomSheet(onDismissRequest = { selectedBadge = null }) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                val reference = when (badge) {
                    OfficialBadge.FOUNDER -> resolveTakoResource(profile.founderIcon, "/v1/badges/founder.png")
                    OfficialBadge.INFLUENCE -> resolveTakoResource(profile.verifiedIcon, "/v1/badges/verified.png")
                }
                reference?.let { OfficialBadgeImage(it, null, 52.dp, badge.title) }
                Spacer(Modifier.height(14.dp))
                Text(badge.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(badge.description, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun OfficialBadgeImage(reference: String?, fallback: String?, size: androidx.compose.ui.unit.Dp, description: String, onClick: (() -> Unit)? = null) {
    val context = LocalContext.current
    var retryWithFallback by remember(reference, fallback) { mutableStateOf(false) }
    val url = remember(reference, fallback, retryWithFallback) {
        if (retryWithFallback) resolveTakoResource(null, fallback) else resolveTakoResource(reference, fallback)
    }
    if (url != null) {
        val request = remember(url) {
            ImageRequest.Builder(context).data(url)
                .memoryCacheKey("tako-badge:$url").diskCacheKey("tako-badge:$url")
                .crossfade(true).build()
        }
        AsyncImage(
            model = request,
            contentDescription = description,
            modifier = Modifier.size(size).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
            contentScale = ContentScale.Fit,
            onError = { if (!retryWithFallback && fallback != null) retryWithFallback = true }
        )
    }
}
