package it.vfsfitvnm.innertube.requests

import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.BrowseResponse
import it.vfsfitvnm.innertube.models.ContinuationResponse
import it.vfsfitvnm.innertube.models.MusicCarouselShelfRenderer
import it.vfsfitvnm.innertube.models.MusicShelfRenderer
import it.vfsfitvnm.innertube.models.bodies.BrowseBody
import it.vfsfitvnm.innertube.models.bodies.ContinuationBody
import it.vfsfitvnm.innertube.utils.from
import it.vfsfitvnm.innertube.utils.runCatchingNonCancellable

suspend fun Innertube.playlistPage(body: BrowseBody) = runCatchingNonCancellable {
    val response = client.post(browse) {
        setBody(body)
        mask("contents,header,microformat")
    }.body<BrowseResponse>()

    val twoColumn = response
        .contents
        ?.twoColumnBrowseResultsRenderer

    val musicDetailHeaderRenderer = response
        .header
        ?.musicDetailHeaderRenderer

    val musicResponsiveHeaderRenderer = twoColumn
        ?.tabs
        ?.firstOrNull()
        ?.tabRenderer
        ?.content
        ?.sectionListRenderer
        ?.contents
        ?.firstNotNullOfOrNull { it.musicResponsiveHeaderRenderer }

    val sectionListRendererContents = twoColumn
        ?.secondaryContents
        ?.sectionListRenderer
        ?.contents
        ?: response
            .contents
            ?.singleColumnBrowseResultsRenderer
            ?.tabs
            ?.firstOrNull()
            ?.tabRenderer
            ?.content
            ?.sectionListRenderer
            ?.contents

    val musicShelfRenderer = sectionListRendererContents
        ?.firstNotNullOfOrNull { it.musicShelfRenderer }

    val musicCarouselShelfRenderer = sectionListRendererContents
        ?.firstNotNullOfOrNull { it.musicCarouselShelfRenderer }

    Innertube.PlaylistOrAlbumPage(
        title = musicDetailHeaderRenderer?.title?.text
            ?: musicResponsiveHeaderRenderer?.title?.text,
        thumbnail = (musicDetailHeaderRenderer?.thumbnail ?: musicResponsiveHeaderRenderer?.thumbnail)
            ?.musicThumbnailRenderer
            ?.thumbnail
            ?.thumbnails
            ?.firstOrNull(),
        authors = musicDetailHeaderRenderer
            ?.subtitle
            ?.splitBySeparator()
            ?.getOrNull(1)
            ?.map { Innertube.Info(name = it.text, endpoint = it.navigationEndpoint?.browseEndpoint) }
            ?: musicResponsiveHeaderRenderer
                ?.straplineTextOne
                ?.runs
                ?.map { Innertube.Info(name = it.text, endpoint = it.navigationEndpoint?.browseEndpoint) },
        year = musicDetailHeaderRenderer
            ?.subtitle
            ?.splitBySeparator()
            ?.getOrNull(2)
            ?.firstOrNull()
            ?.text
            ?: musicResponsiveHeaderRenderer
                ?.subtitle
                ?.splitBySeparator()
                ?.lastOrNull()
                ?.firstOrNull()
                ?.text,
        url = response
            .microformat
            ?.microformatDataRenderer
            ?.urlCanonical,
        songsPage = musicShelfRenderer
            ?.toSongsPage(),
        otherVersions = musicCarouselShelfRenderer
            ?.contents
            ?.mapNotNull(MusicCarouselShelfRenderer.Content::musicTwoRowItemRenderer)
            ?.mapNotNull(Innertube.AlbumItem::from)
    )
}

suspend fun Innertube.playlistPage(body: ContinuationBody) = runCatchingNonCancellable {
    val response = client.post(browse) {
        setBody(body)
        mask("continuationContents,onResponseReceivedActions")
    }.body<ContinuationResponse>()

    response
        .continuationContents
        ?.musicShelfContinuation
        ?.toSongsPage()
        ?: response
            .onResponseReceivedActions
            ?.firstNotNullOfOrNull { it.appendContinuationItemsAction?.continuationItems }
            ?.let { contentsToSongsPage(it) }
}

private fun MusicShelfRenderer?.toSongsPage() =
    contentsToSongsPage(
        contents = this?.contents,
        legacyContinuation = this
            ?.continuations
            ?.firstOrNull()
            ?.nextContinuationData
            ?.continuation
    )

private fun contentsToSongsPage(
    contents: List<MusicShelfRenderer.Content>?,
    legacyContinuation: String? = null
): Innertube.ItemsPage<Innertube.SongItem> {
    val items = contents
        ?.mapNotNull(MusicShelfRenderer.Content::musicResponsiveListItemRenderer)
        ?.mapNotNull(Innertube.SongItem::from)

    val itemContinuation = contents
        ?.lastOrNull { it.continuationItemRenderer != null }
        ?.continuationItemRenderer
        ?.continuationEndpoint
        ?.continuationCommand
        ?.token

    return Innertube.ItemsPage(
        items = items,
        continuation = itemContinuation ?: legacyContinuation
    )
}
