@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppDimens
import com.myiptv.tv.ui.theme.AppText
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------------------------
// Focus
// ---------------------------------------------------------------------------------------------

/** Demande le focus sans planter si le nœud n'est pas encore attaché (élément lazy non composé). */
fun FocusRequester.tryRequestFocus(): Boolean = try {
    requestFocus()
    true
} catch (e: IllegalStateException) {
    false
}

/** Réessaie quelques images si l'élément n'est pas encore placé. */
suspend fun FocusRequester.requestFocusWithRetry(attempts: Int = 8): Boolean {
    repeat(attempts) {
        if (tryRequestFocus()) return true
        delay(32)
    }
    return false
}

/**
 * Ignore le relâchement de OK / Entrée quand l'appui a commencé sur un autre élément : après une validation
 * au clavier, le focus change touche encore enfoncée et le relâchement cliquerait ici.
 */
@Composable
fun Modifier.ignoreStrayRelease(): Modifier {
    var focusedHere by remember { mutableStateOf(false) }
    var pressedHere by remember { mutableStateOf(false) }
    return onFocusChanged {
        focusedHere = it.isFocused
        if (!it.isFocused) pressedHere = false
    }
        .onPreviewKeyEvent { event ->
            val confirm = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
            when {
                !confirm || !focusedHere -> false
                event.type == KeyEventType.KeyDown -> {
                    pressedHere = true
                    false
                }
                else -> {
                    val stray = !pressedHere
                    pressedHere = false
                    stray
                }
            }
        }
}

/** Surface cliquable standard : agrandissement + contour blanc épais au focus, touche Menu de la télécommande. */
@Composable
fun FocusSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onMenu: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(12.dp),
    focusedScale: Float = 1.05f,
    containerColor: Color = AppColors.Surface,
    focusedContainerColor: Color = AppColors.SurfaceHigh,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val menuModifier = if (onMenu != null) {
        Modifier.onKeyEvent { event ->
            if (event.key == Key.Menu) {
                if (event.type == KeyEventType.KeyUp) onMenu()
                true
            } else {
                false
            }
        }
    } else {
        Modifier
    }
    Surface(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .then(menuModifier),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = containerColor,
            contentColor = AppColors.OnSurface,
            focusedContainerColor = focusedContainerColor,
            focusedContentColor = Color.White,
            pressedContainerColor = focusedContainerColor,
            pressedContentColor = Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusedScale),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(border = BorderStroke(3.dp, AppColors.Focus), shape = shape),
            pressedBorder = Border(border = BorderStroke(3.dp, AppColors.Primary), shape = shape),
        ),
    ) {
        content(focused)
    }
}

/**
 * Bouton « ⋮ » placé au bout d'une ligne : ouvre le menu d'options avec flèche droite + OK,
 * pour les télécommandes sans touche Menu.
 */
@Composable
fun OptionsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    FocusSurface(onClick = onClick, modifier = modifier) {
        AppIcon(Icons.Filled.MoreVert, modifier = Modifier.padding(14.dp))
    }
}

// ---------------------------------------------------------------------------------------------
// Éléments simples
// ---------------------------------------------------------------------------------------------

@Composable
fun AppIcon(
    imageVector: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = AppColors.OnSurface,
    size: Dp = 24.dp,
) {
    Image(
        imageVector = imageVector,
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    FocusSurface(
        onClick = { if (enabled) onClick() },
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        containerColor = if (primary) AppColors.Primary.copy(alpha = 0.85f) else AppColors.Surface,
        focusedContainerColor = if (primary) AppColors.Primary else AppColors.SurfaceHigh,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (icon != null) AppIcon(icon, size = 22.dp)
            Text(
                text = text,
                style = AppText.BodyStrong,
                color = if (enabled) AppColors.OnSurface else AppColors.OnSurfaceDim,
                // Un libellé de bouton ne se coupe jamais en deux (« Fav / ori »).
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Bouton « ← » en haut à gauche d'un écran, équivalent à la touche Retour. */
@Composable
fun BackButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ActionButton(text, onClick = onClick, modifier = modifier, icon = Icons.AutoMirrored.Filled.ArrowBack)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = AppText.Section,
        modifier = modifier.padding(top = 18.dp, bottom = 10.dp),
    )
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = AppText.Body, color = AppColors.OnSurfaceDim)
    }
}

/** En-tête d'écran : bouton « ← Retour » puis titre. */
@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        BackButton("Retour", onClick = onBack)
        Text(title, style = AppText.Display, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Colonne plein écran avec marges overscan. */
@Composable
fun ScreenColumn(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .padding(horizontal = AppDimens.ScreenHorizontal, vertical = AppDimens.ScreenVertical),
        content = content,
    )
}

/** Barre de progression simple (fraction null = indéterminée, affichée à 30 %). */
@Composable
fun ProgressBar(fraction: Float?, modifier: Modifier = Modifier, color: Color = AppColors.Primary) {
    Box(
        modifier
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(AppColors.SurfaceHigh),
    ) {
        val f = (fraction ?: 0.3f).coerceIn(0f, 1f)
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(f)
                .background(color),
        )
    }
}

/** Indicateur de chargement léger (arc animé dessiné sur un Canvas). */
@Composable
fun LoadingIndicator(modifier: Modifier = Modifier, size: Dp = 48.dp, color: Color = AppColors.Primary) {
    val transition = rememberInfiniteTransition(label = "loading")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "angle",
    )
    Canvas(modifier.size(size)) {
        val stroke = this.size.minDimension * 0.1f
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 270f,
            useCenter = false,
            style = Stroke(width = stroke),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Images distantes (logos, affiches)
// ---------------------------------------------------------------------------------------------

/**
 * Image distante redimensionnée à la taille affichée (jamais en pleine résolution en mémoire).
 * Une initiale est dessinée derrière l'image pour servir de repli.
 */
@Composable
fun RemoteImage(
    url: String?,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    fallbackText: String = "",
    contentScale: ContentScale = ContentScale.Fit,
    shape: Shape = RoundedCornerShape(8.dp),
    background: Color = AppColors.SurfaceHigh,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val widthPx = with(density) { width.roundToPx() }
    val heightPx = with(density) { height.roundToPx() }
    Box(
        modifier
            .size(width, height)
            .clip(shape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        val initial = fallbackText.trim().take(2).uppercase()
        if (initial.isNotEmpty()) {
            Text(initial, style = AppText.BodyStrong, color = AppColors.OnSurfaceDim)
        }
        if (!url.isNullOrBlank()) {
            val request = remember(url, widthPx, heightPx) {
                ImageRequest.Builder(context)
                    .data(url)
                    .size(widthPx, heightPx)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Saisie de texte
// ---------------------------------------------------------------------------------------------

/**
 * [openOnClick] : le focus seul n'ouvre pas le clavier, il faut OK. Retour ou la validation referme le
 * clavier en gardant le focus sur le champ : les flèches passent alors aux éléments voisins.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    openOnClick: Boolean = false,
    onOpen: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val inputRequester = remember { FocusRequester() }
    val boxRequester = focusRequester ?: remember { FocusRequester() }
    var editing by remember { mutableStateOf(!openOnClick) }
    var inputFocused by remember { mutableStateOf(false) }

    var openings by remember { mutableIntStateOf(0) }

    // Le champ n'accepte le focus qu'une fois activé : on insiste jusqu'à ce qu'il l'ait, sinon la saisie serait perdue.
    LaunchedEffect(openings) {
        if (openings == 0) return@LaunchedEffect
        repeat(10) {
            if (!inputFocused) {
                inputRequester.tryRequestFocus()
                withFrameNanos {}
            }
        }
        if (inputFocused) keyboard?.show() else editing = false
    }

    fun stopEditing() {
        keyboard?.hide()
        boxRequester.requestFocus()
        editing = false
    }

    fun submit() {
        if (openOnClick) stopEditing()
        onImeAction?.invoke()
    }
    Column(modifier) {
        if (label.isNotEmpty()) {
            Text(label, style = AppText.Caption, modifier = Modifier.padding(bottom = 6.dp))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (focused) AppColors.SurfaceHigh else AppColors.Surface)
                .border(
                    width = if (focused) 3.dp else 1.dp,
                    color = if (focused) AppColors.Focus else AppColors.SurfaceHigh,
                    shape = RoundedCornerShape(10.dp),
                )
                .then(
                    if (openOnClick) {
                        Modifier
                            .focusRequester(boxRequester)
                            .onFocusChanged { focused = it.hasFocus }
                            .ignoreStrayRelease()
                            .clickable(interactionSource = null, indication = null) {
                                onOpen()
                                editing = true
                                openings++
                            }
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(placeholder, style = AppText.Body, color = AppColors.OnSurfaceDim)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = editing,
                singleLine = true,
                textStyle = TextStyle(color = AppColors.OnSurface, fontSize = 20.sp),
                cursorBrush = SolidColor(AppColors.Primary),
                visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
                keyboardActions = KeyboardActions(
                    onDone = { onImeAction?.invoke() ?: focusManager.moveFocus(FocusDirection.Down) },
                    onGo = { submit() },
                    onSearch = { submit() },
                    onSend = { submit() },
                    onNext = { onImeAction?.invoke() ?: focusManager.moveFocus(FocusDirection.Down) },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(if (openOnClick) inputRequester else boxRequester)
                    .onFocusChanged {
                        if (!openOnClick) {
                            focused = it.isFocused
                        } else if (inputFocused && !it.isFocused) {
                            editing = false
                        }
                        inputFocused = it.isFocused
                    }
                    .onInterceptKeyBeforeSoftKeyboard { event ->
                        val back = openOnClick && event.key == Key.Back
                        if (back && event.type == KeyEventType.KeyUp) stopEditing()
                        back
                    }
                    // Le champ texte garde sinon les flèches de la télécommande : on les rend à la navigation.
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
                            Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
                            Key.DirectionLeft -> value.isEmpty() && focusManager.moveFocus(FocusDirection.Left)
                            Key.DirectionRight -> value.isEmpty() && focusManager.moveFocus(FocusDirection.Right)
                            else -> false
                        }
                    },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Dialogues
// ---------------------------------------------------------------------------------------------

data class DialogOption(val label: String, val onClick: () -> Unit)

/**
 * Menu contextuel en surimpression ; chaque option ferme le dialogue après exécution.
 * « ← Retour » reste visible sous la liste ; [showBack] false si les options contiennent déjà « Annuler ».
 */
@Composable
fun OptionsDialog(
    title: String,
    options: List<DialogOption>,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    focusedIndex: Int = 0,
    showBack: Boolean = true,
) {
    Dialog(onDismissRequest = onDismiss) {
        val firstRequester = remember { FocusRequester() }
        Column(
            Modifier
                .widthIn(min = 360.dp, max = 560.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AppColors.Surface)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = AppText.Section, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = AppText.Caption)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                options.forEachIndexed { index, option ->
                    DialogRow(option.label, if (index == focusedIndex) Modifier.focusRequester(firstRequester) else Modifier) {
                        option.onClick()
                        onDismiss()
                    }
                }
            }
            if (showBack) DialogRow("← Retour", onClick = onDismiss)
        }
        LaunchedEffect(Unit) { firstRequester.requestFocusWithRetry() }
    }
}

@Composable
private fun DialogRow(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusSurface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        focusedScale = 1.02f,
        containerColor = AppColors.SurfaceHigh.copy(alpha = 0.5f),
    ) {
        Text(label, style = AppText.Body, modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp))
    }
}

/** Dialogue de saisie d'un texte (renommage, mot-clé…). */
@Composable
fun TextInputDialog(
    title: String,
    initialValue: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    placeholder: String = "",
) {
    Dialog(onDismissRequest = onDismiss) {
        var value by remember { mutableStateOf(initialValue) }
        val fieldRequester = remember { FocusRequester() }
        Column(
            Modifier
                .width(560.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AppColors.Surface)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = AppText.Section)
            TvTextField(
                value = value,
                onValueChange = { value = it },
                label = "",
                placeholder = placeholder,
                imeAction = ImeAction.Done,
                onImeAction = {
                    onDismiss()
                    onConfirm(value)
                },
                focusRequester = fieldRequester,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton(confirmLabel, onClick = {
                    onDismiss()
                    onConfirm(value)
                }, primary = true)
                ActionButton("Annuler", onClick = onDismiss)
            }
        }
        LaunchedEffect(Unit) { fieldRequester.requestFocusWithRetry() }
    }
}

/** Petit bandeau d'état (rafraîchissement, erreur…). */
@Composable
fun StatusChip(text: String, modifier: Modifier = Modifier, color: Color = AppColors.Primary) {
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(color.copy(alpha = 0.18f))
            .padding(PaddingValues(horizontal = 14.dp, vertical = 6.dp)),
    ) {
        Text(text, style = AppText.Caption, color = color)
    }
}

/** Pastille de filtre sélectionnable (recherche, Films / Séries). */
@Composable
fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FocusSurface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        containerColor = if (selected) AppColors.Primary.copy(alpha = 0.8f) else AppColors.Surface,
        focusedContainerColor = if (selected) AppColors.Primary else AppColors.SurfaceHigh,
    ) {
        Text(label, style = AppText.BodyStrong, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
    }
}
