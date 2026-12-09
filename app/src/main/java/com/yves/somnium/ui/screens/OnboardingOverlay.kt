package com.yves.somnium.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yves.somnium.R
import com.yves.somnium.ui.components.CRESCENT_ASPECT
import com.yves.somnium.ui.components.CrescentMoon
import com.yves.somnium.ui.theme.LocalSomniumColors

/**
 * First launch: one black room, the mark, and what the app actually does.
 *
 * The old four-page walkthrough still described the pre-redesign layout, so it
 * is replaced by a single statement on the same black ground as the home page.
 */
@Composable
fun OnboardingOverlay(onFinish: () -> Unit) {
    val colors = LocalSomniumColors.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        TextButton(
            onClick = onFinish,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 10.dp)
        ) {
            Text(
                stringResource(R.string.skip),
                color = Color.White.copy(alpha = 0.42f),
                fontSize = 12.sp,
                letterSpacing = 1.4.sp
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CrescentMoon(
                isPlaying = false,
                isPaused = false,
                accent = colors.accentPrimary,
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .aspectRatio(CRESCENT_ASPECT)
            )

            Spacer(Modifier.height(8.dp))

            Text(
                stringResource(R.string.app_name).uppercase(),
                fontSize = 12.sp,
                letterSpacing = 4.6.sp,
                color = Color.White.copy(alpha = 0.88f)
            )

            Spacer(Modifier.height(26.dp))

            Text(
                stringResource(R.string.intro_body),
                fontSize = 14.sp,
                lineHeight = 26.sp,
                color = Color.White.copy(alpha = 0.68f),
                textAlign = TextAlign.Center
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 30.dp, end = 30.dp, bottom = 30.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .border(1.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(26.dp))
                .clickable(onClick = onFinish),
            contentAlignment = Alignment.Center
        ) {
            Text(
                stringResource(R.string.onboarding_start),
                fontSize = 13.sp,
                letterSpacing = 2.2.sp,
                color = Color.White
            )
        }
    }
}
