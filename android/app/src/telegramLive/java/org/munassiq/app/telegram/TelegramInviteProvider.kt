package org.munassiq.app.telegram

import android.net.Uri
import androidx.core.content.FileProvider

class TelegramInviteProvider : FileProvider() {
    override fun getType(uri: Uri): String? =
        if (uri.lastPathSegment?.endsWith(".mnsq") == true) telegramInviteMime else super.getType(uri)
}
