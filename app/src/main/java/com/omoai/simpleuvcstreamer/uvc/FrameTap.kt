package com.omoai.simpleuvcstreamer.uvc

/** The native preview slot is destructive. Give the sender priority and mirror only
 * the latest JPEG to the optional UI, without a queue or a second JPEG encode. */
internal object FrameTap {
    private var sending = false
    private var preview = false
    private var mirrored: ByteArray? = null

    @Synchronized fun previewEnabled(channel: Int, enabled: Boolean) {
        if (channel == 0) {
            preview = enabled
            if (!enabled) mirrored = null
        }
        if (UvcNative.isLibLoaded)
            UvcNative.nativeSetPreviewEnabled(channel, enabled || (channel == 0 && sending))
    }

    @Synchronized fun takePreview(channel: Int): ByteArray? =
        if (channel == 0 && sending) mirrored.also { mirrored = null }
        else UvcNative.nativeTakeLatestFrame(channel)

    @Synchronized fun sendEnabled(enabled: Boolean) {
        sending = enabled
        mirrored = null
        if (UvcNative.isLibLoaded) UvcNative.nativeSetPreviewEnabled(0, enabled || preview)
    }

    @Synchronized fun takeForMouth(): ByteArray? {
        if (!sending) return null
        val jpeg = UvcNative.nativeTakeLatestFrame(0) ?: return null
        if (preview) mirrored = jpeg
        return jpeg
    }
}
