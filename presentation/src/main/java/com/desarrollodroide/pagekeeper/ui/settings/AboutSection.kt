package com.desarrollodroide.pagekeeper.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Which server this device is signed in to, and the way out of it. A card of its own at the top,
 * in the brand colour: it is the one setting that is about the account rather than the app.
 */
@Composable
fun AboutSection(
    onNavigateToTermsOfUse: () -> Unit,
    onNavigateToPrivacyPolicy: () -> Unit,
    onSendFeedback: () -> Unit,
    onNavigateToSourceCode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsGroup(title = "About", modifier = modifier, accent = SettingsAccents.about) {

        ClickableOption(
            title = "Source Code",
            icon = Icons.Filled.Code,
            trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
            onClick = onNavigateToSourceCode
        )
        ClickableOption(
            title = "Send Feedback",
            icon = Icons.Filled.Feedback,
            trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
            onClick = onSendFeedback
        )
        ClickableOption(
            title = "Terms of Use",
            icon = Icons.Filled.Gavel,
            onClick = onNavigateToTermsOfUse
        )
        ClickableOption(
            title = "Privacy policy",
            icon = Icons.Filled.Security,
            onClick = onNavigateToPrivacyPolicy
        )
    }
}
