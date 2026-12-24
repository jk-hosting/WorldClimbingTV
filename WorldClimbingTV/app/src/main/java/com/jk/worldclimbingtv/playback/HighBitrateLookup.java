package com.jk.worldclimbingtv.playback;

import androidx.annotation.Nullable;
import com.liskovsoft.googlecommon.common.helpers.RetrofitHelper;
import com.liskovsoft.youtubeapi.app.AppService;
import com.liskovsoft.youtubeapi.common.helpers.AppClient;
import com.liskovsoft.youtubeapi.videoinfo.V2.VideoInfoApi;
import com.liskovsoft.youtubeapi.videoinfo.V2.VideoInfoApiHelper;
import com.liskovsoft.youtubeapi.videoinfo.models.VideoInfoHls;

/**
 * Asks YouTube for a replay's HLS playlist, the only place the high-bitrate 1080p is listed. The
 * same request as the engine's own "high bitrate formats" option, which only asks for 1080p at up
 * to 30 fps and leaves out the 50 and 60 fps rounds. Java, because the engine's client list is
 * internal to its Kotlin module.
 */
final class HighBitrateLookup {

    private HighBitrateLookup() {}

    /** Blocking: network. */
    @Nullable
    static String playlistUrl(String videoId) {
        AppClient client = AppClient.VISIONOS;
        VideoInfoHls info = RetrofitHelper.get(
                RetrofitHelper.create(VideoInfoApi.class).getVideoInfoHls(
                        VideoInfoApiHelper.getVideoInfoQuery(client, videoId, null),
                        AppService.instance().getVisitorData(),
                        client.getUserAgent(), client.getInnerTubeName(), client.getClientVersion()),
                /* auth= */ false);
        return info != null ? info.getHlsManifestUrl() : null;
    }
}
