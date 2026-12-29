package com.desarrollodroide.pagekeeper.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.desarrollodroide.pagekeeper.R

@Composable
fun TermsOfUseScreen(
    onBack: () -> Unit
) {
    val appName = stringResource(R.string.app_name)
    val sections = remember(appName) { termsOfUseSections(appName) }
    LegalDocumentScreen(
        title = "Terms of Use",
        sections = sections,
        onBack = onBack,
    )
}

private fun termsOfUseSections(appName: String) = listOf(
        LegalSection(
            heading = "1. Acceptance of Terms",
            body = "By accessing and using $appName, you agree to be bound by these Terms of Use.",
        ),
        LegalSection(
            heading = "2. License for the App",
            body = "$appName is provided under the Apache 2.0 License, allowing personal and commercial use, redistribution, and modification under the terms specified in the LICENSE file included with the source code.",
        ),
        LegalSection(
            heading = "3. Disclaimer",
            body = "$appName is provided 'as is', without any warranties, expressed or implied, including, but not limited to, the implied warranties of merchantability and fitness for a particular purpose.",
        ),
        LegalSection(
            heading = "4. Limitations of Liability",
            body = "In no event shall $appName, or its contributors be liable for any direct, indirect, incidental, special, exemplary, or consequential damages (including, but not limited to, procurement of substitute goods or services; loss of use, data, or profits; or business interruption) however caused and on any theory of liability, whether in contract, strict liability, or tort (including negligence or otherwise) arising in any way out of the use of this software, even if advised of the possibility of such damage.",
        ),
        LegalSection(
            heading = "5. Modifications to Terms",
            body = "We may revise these terms of use for $appName at any time without notice. By using this app, you are agreeing to be bound by the then current version of these terms of use.",
        ),
        LegalSection(
            heading = "6. Governing Law",
            body = "Any claim relating to $appName shall be governed by the laws of the app owner's jurisdiction without regard to its conflict of law provisions.",
        ),
)
