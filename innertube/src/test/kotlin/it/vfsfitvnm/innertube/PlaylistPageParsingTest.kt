package it.vfsfitvnm.innertube

import it.vfsfitvnm.innertube.models.BrowseResponse
import it.vfsfitvnm.innertube.models.ContinuationResponse
import it.vfsfitvnm.innertube.models.MusicResponsiveListItemRenderer
import it.vfsfitvnm.innertube.utils.from
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistPageParsingTest {
    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    @Test
    fun parsesTwoColumnPlaylistAndContinuationItemRenderer() {
        val raw = """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "musicResponsiveHeaderRenderer": {
                                  "title": { "runs": [{ "text": "Kill" }] },
                                  "subtitle": { "runs": [{ "text": "Playlist" }, { "text": " • " }, { "text": "2026" }] }
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ],
                  "secondaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "musicPlaylistShelfRenderer": {
                            "contents": [
                              {
                                "musicResponsiveListItemRenderer": {
                                  "flexColumns": [
                                    {
                                      "musicResponsiveListItemFlexColumnRenderer": {
                                        "text": {
                                          "runs": [
                                            {
                                              "text": "Remember the Name",
                                              "navigationEndpoint": {
                                                "watchEndpoint": { "videoId": "MJD39Aja1Is" }
                                              }
                                            }
                                          ]
                                        }
                                      }
                                    },
                                    {
                                      "musicResponsiveListItemFlexColumnRenderer": {
                                        "text": {
                                          "runs": [{ "text": "Fort Minor" }]
                                        }
                                      }
                                    }
                                  ],
                                  "fixedColumns": [
                                    {
                                      "musicResponsiveListItemFixedColumnRenderer": {
                                        "text": { "runs": [{ "text": "3:50" }] }
                                      }
                                    }
                                  ]
                                }
                              },
                              {
                                "continuationItemRenderer": {
                                  "continuationEndpoint": {
                                    "continuationCommand": { "token": "NEXT_TOKEN_123" }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val parsed = json.decodeFromString<BrowseResponse>(raw)
        val twoCol = parsed.contents?.twoColumnBrowseResultsRenderer
        assertNotNull(twoCol)

        val header = twoCol?.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents
            ?.firstNotNullOfOrNull { it.musicResponsiveHeaderRenderer }
        assertEquals("Kill", header?.title?.text)

        val shelf = twoCol?.secondaryContents?.sectionListRenderer?.contents
            ?.firstNotNullOfOrNull { it.musicShelfRenderer }
        assertNotNull(shelf)
        assertEquals(2, shelf?.contents?.size)
        assertEquals(
            "MJD39Aja1Is",
            shelf?.contents?.first()?.musicResponsiveListItemRenderer?.flexColumns?.first()
                ?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.first()
                ?.navigationEndpoint?.watchEndpoint?.videoId
        )
        assertEquals(
            "NEXT_TOKEN_123",
            shelf?.contents?.last()?.continuationItemRenderer?.continuationEndpoint
                ?.continuationCommand?.token
        )
    }

    @Test
    fun parsesAppendContinuationItemsAction() {
        val raw = """
            {
              "onResponseReceivedActions": [
                {
                  "appendContinuationItemsAction": {
                    "continuationItems": [
                      {
                        "musicResponsiveListItemRenderer": {
                          "flexColumns": [
                            {
                              "musicResponsiveListItemFlexColumnRenderer": {
                                "text": {
                                  "runs": [
                                    {
                                      "text": "Track 2",
                                      "navigationEndpoint": {
                                        "watchEndpoint": { "videoId": "qzUkS2NExlg" }
                                      }
                                    }
                                  ]
                                }
                              }
                            }
                          ]
                        }
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = json.decodeFromString<ContinuationResponse>(raw)
        val items = parsed.onResponseReceivedActions
            ?.firstNotNullOfOrNull { it.appendContinuationItemsAction?.continuationItems }
        assertEquals(1, items?.size)
        assertEquals(
            "qzUkS2NExlg",
            items?.first()?.musicResponsiveListItemRenderer?.flexColumns?.first()
                ?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.first()
                ?.navigationEndpoint?.watchEndpoint?.videoId
        )
    }

    @Test
    fun skipsItemWithBrowseEndpointInsteadOfCrashing() {
        val raw = """
            {
              "flexColumns": [
                {
                  "musicResponsiveListItemFlexColumnRenderer": {
                    "text": {
                      "runs": [
                        {
                          "text": "Unavailable or Browse Item",
                          "navigationEndpoint": {
                            "browseEndpoint": { "browseId": "UC12345" }
                          }
                        }
                      ]
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val renderer = json.decodeFromString<MusicResponsiveListItemRenderer>(raw)
        val song = Innertube.SongItem.from(renderer)
        assertNull(song)
    }
}
