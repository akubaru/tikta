// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.getTransitionAnimationScale
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.UncachedInputMethodManagerUtils
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.preferences.settingsBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun WelcomeWizard(
    close: () -> Unit,
    finish: () -> Unit
) {
    val ctx = LocalContext.current
    val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    fun determineStep(): Int = when {
        !UncachedInputMethodManagerUtils.isThisImeEnabled(ctx, imm) -> 0
        !UncachedInputMethodManagerUtils.isThisImeCurrent(ctx, imm) -> 2
        else -> 3
    }
    var step by rememberSaveable { mutableIntStateOf(determineStep()) }
    LaunchedEffect(step) {
        // there is no callback when a keyboard is selected
        while (step == 2) {
            delay(100)
            if (withContext(Dispatchers.IO) { UncachedInputMethodManagerUtils.isThisImeCurrent(ctx, imm) })
                step = 3
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        step = determineStep().coerceAtLeast(1) // don't start again if it wasn't enabled
    }
    WelcomeWizardContent(
        step = step,
        onStart = { step = 1 },
        onEnable = {
            val intent = Intent()
            intent.action = Settings.ACTION_INPUT_METHOD_SETTINGS
            intent.addCategory(Intent.CATEGORY_DEFAULT)
            launcher.launch(intent)
        },
        onSwitch = imm::showInputMethodPicker,
        onConfigure = close,
        onFinish = finish
    )
}

@Composable
fun WelcomeWizardContent(
    step: Int, // 0 is the welcome page
    onStart: () -> Unit,
    onEnable: () -> Unit,
    onSwitch: () -> Unit,
    onConfigure: () -> Unit,
    onFinish: () -> Unit,
) {
    val scale = getTransitionAnimationScale(LocalContext.current)
    Surface(Modifier.fillMaxSize(), color = settingsBackground) {
        AnimatedContent(
            targetState = step == 0,
            transitionSpec = {
                val slide = tween<IntOffset>((400 * scale).toInt(), easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f))
                (slideInHorizontally(slide) { it / 6 } + fadeIn(tween((250 * scale).toInt(), (80 * scale).toInt()))) togetherWith
                    (slideOutHorizontally(slide) { -it / 6 } + fadeOut(tween((80 * scale).toInt())))
            },
        ) { isWelcome ->
            if (isWelcome) WizardPage({ WelcomeText() }) { BigButton(stringResource(R.string.setup_start_action), onClick = onStart) }
            else WizardPage({ SetupText(step) }) { Steps(step, onEnable, onSwitch, onConfigure, onFinish) }
        }
    }
}

/** [content] is below the [header], or next to it if there is not enough height */
@Composable
private fun WizardPage(header: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val minHeight = maxHeight
        if (isWideScreen())
            Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(
                    Modifier.weight(0.4f).fillMaxHeight().verticalScroll(rememberScrollState()).heightIn(min = minHeight).padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.Center,
                    content = header
                )
                Column(
                    Modifier.weight(0.6f).fillMaxHeight().verticalScroll(rememberScrollState()).heightIn(min = minHeight).padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.Center,
                    content = content
                )
            }
        else
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = minHeight).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(Modifier.widthIn(max = 480.dp).weight(1f), verticalArrangement = Arrangement.Center, content = header)
                Column(Modifier.widthIn(max = 480.dp).padding(top = 32.dp), content = content)
            }
    }
}

@Composable
private fun appName() = stringResource(LocalContext.current.applicationInfo.labelRes)

@Composable
private fun ColumnScope.WelcomeText() {
    val size = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { size.animateTo(1f, spring(0.5f, Spring.StiffnessLow)) }
    Box(Modifier.scale(size.value)) { IconOrImage(R.mipmap.ic_launcher_round, null, 112) }
    Spacer(Modifier.height(32.dp))
    Text(stringResource(R.string.setup_welcome_title, appName()), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
    if (JniUtils.sHaveGestureLib)
        Text(stringResource(R.string.setup_welcome_additional_description), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(16.dp))
    Text(
        stringResource(R.string.setup_welcome_offline),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ColumnScope.SetupText(step: Int) {
    Text(
        stringResource(if (step < 3) R.string.setup_steps_title else R.string.setup_step3_title, appName()),
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Bold
    )
    Spacer(Modifier.height(20.dp))
    val progress by animateFloatAsState((step - 1) / 2f, spring(0.8f, Spring.StiffnessLow))
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(8.dp).clearAndSetSemantics { }, // the steps contain the same information
        trackColor = MaterialTheme.colorScheme.secondaryContainer
    )
}

@Composable
private fun Steps(step: Int, onEnable: () -> Unit, onSwitch: () -> Unit, onConfigure: () -> Unit, onFinish: () -> Unit) {
    val name = appName()
    Step(1, step, stringResource(R.string.setup_step1_title, name), stringResource(R.string.setup_step1_instruction, name)) {
        BigButton(stringResource(R.string.setup_step1_action), onClick = onEnable)
    }
    Step(2, step, stringResource(R.string.setup_step2_title, name), stringResource(R.string.setup_step2_instruction, name)) {
        BigButton(stringResource(R.string.setup_step2_action), onClick = onSwitch)
        SecondaryButton(stringResource(R.string.setup_step3_action), onConfigure)
    }
    Step(3, step, stringResource(R.string.setup_step3_short), stringResource(R.string.setup_step3_instruction, name)) {
        BigButton(stringResource(R.string.setup_finish_action), onClick = onFinish)
        SecondaryButton(stringResource(R.string.setup_step3_action), onConfigure)
    }
}

/** shows instruction and buttons if it's the [currentStep], a check mark if it's done, and only the title otherwise */
@Composable
private fun Step(step: Int, currentStep: Int, title: String, instruction: String, buttons: @Composable ColumnScope.() -> Unit) {
    val isCurrent = step == currentStep
    val isDone = step < currentStep || currentStep == 3
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(if (isCurrent) colors.surfaceBright else colors.surfaceContainerHigh)
    val corner by animateDpAsState(if (isCurrent) 28.dp else 20.dp, spring(0.6f, Spring.StiffnessMediumLow))
    val numberBackground by animateColorAsState(if (isCurrent || isDone) colors.primary else colors.surfaceContainerHighest)
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).semantics(mergeDescendants = !isCurrent) { selected = isCurrent },
        shape = RoundedCornerShape(corner),
        color = background,
        contentColor = colors.onSurface
    ) {
        Column(Modifier.animateContentSize(spring(0.8f, Spring.StiffnessMediumLow)).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(numberBackground, CircleShape), contentAlignment = Alignment.Center) {
                    if (isDone)
                        Icon(painterResource(R.drawable.ic_setup_check), stringResource(R.string.setup_step_done), Modifier.size(24.dp), colors.onPrimary)
                    else
                        Text(step.toString(), color = if (isCurrent) colors.onPrimary else colors.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    title,
                    Modifier.padding(start = 16.dp).weight(1f),
                    color = if (isCurrent) colors.onSurface else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.titleMedium
                )
            }
            if (isCurrent) {
                Text(instruction, Modifier.padding(top = 12.dp, bottom = 16.dp), colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                buttons()
            }
        }
    }
}

@Composable
private fun BigButton(text: String, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 12.dp else 28.dp, spring(0.6f, Spring.StiffnessMedium))
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
        interactionSource = interactionSource
    ) { Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
}

@Composable
private fun SecondaryButton(text: String, onClick: () -> Unit) =
    TextButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 4.dp)) { Text(text) }

@Preview
@Composable
private fun Preview() {
    Theme(previewDark) {
        Surface {
            WelcomeWizard({}) {  }
        }
    }
}

@Preview(
    // content cut off on real device, but not here... great?
    device = "spec:orientation=landscape,width=400dp,height=780dp"
)
@Composable
private fun WidePreview() {
    Theme(previewDark) {
        Surface {
            WelcomeWizard({}) {  }
        }
    }
}
