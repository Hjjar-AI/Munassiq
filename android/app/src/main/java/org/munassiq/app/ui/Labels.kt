package org.munassiq.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable fun label(key: String): String {
    val context=LocalContext.current
    val resource=context.resources.getIdentifier(key,"string",context.packageName)
    return if(resource!=0)context.getString(resource) else context.getString(org.munassiq.app.R.string.details)
}
