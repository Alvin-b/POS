package com.alvinb.counterpos.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.alvinb.counterpos.R
import com.alvinb.counterpos.data.butchery.ButcheryEntryMode
import com.alvinb.counterpos.data.butchery.ButcheryPricing
import com.alvinb.counterpos.data.local.entity.ButcheryConfigEntity
import com.alvinb.counterpos.data.local.entity.ButcheryCutEntity

internal object ButcheryPalette {
    val EmeraldHeader = Color(0xFF1F8E4E)
    val EmeraldSelected = Color(0xFF1E8D4E)
    val SlateButton = Color(0xFF2B3E50)
    val SoftSurface = Color(0xFFF3F6F4)
    val KeypadCellBg = Color(0xFFFFFFFF)
    val KeypadBorder = Color(0xFFE1E8E4)
}

private val ButcheryLightColorScheme = androidx.compose.material3.lightColorScheme(
    primary = ButcheryPalette.EmeraldHeader,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8F3E8),
    onPrimaryContainer = Color(0xFF07553F),
    secondary = ButcheryPalette.SlateButton,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF0F172A),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCCFBF1),
    onTertiaryContainer = Color(0xFF134E4A),
    error = Color(0xFFB42318),
    onError = Color.White,
    errorContainer = Color(0xFFFEE4E2),
    onErrorContainer = Color(0xFF7A271A),
    background = ButcheryPalette.SoftSurface,
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0)
)

@Composable
internal fun ButcheryLightTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ButcheryLightColorScheme,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        content = content
    )
}

internal fun butcheryDrawableRes(iconKey: String): Int = when (iconKey.lowercase()) {
    "goat" -> R.drawable.img_butchery_goat
    "chicken" -> R.drawable.img_butchery_chicken
    "matumbo" -> R.drawable.img_butchery_matumbo
    "pork" -> R.drawable.img_butchery_pork
    else -> R.drawable.img_butchery_beef
}

@Composable
internal fun ButcheryCutImage(
    iconKey: String,
    photoUri: String?,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val fallbackPainter = painterResource(id = butcheryDrawableRes(iconKey))
    val cleanUri = photoUri?.trim()?.takeIf(String::isNotBlank)
    if (cleanUri != null) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(cleanUri)
                .crossfade(true)
                .build(),
            contentDescription = contentDescription,
            placeholder = fallbackPainter,
            error = fallbackPainter,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Image(
            painter = fallbackPainter,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    }
}

@Composable
fun ButcheryPosScreen(
    config: ButcheryConfigEntity?,
    cuts: List<ButcheryCutEntity>,
    canUndoLastSale: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onUndoLastSale: () -> Unit,
    onRecordSale: (
        cut: ButcheryCutEntity,
        weightGrams: Int,
        totalKsh: Int,
        paymentMethod: String,
        entryMode: String
    ) -> Unit,
    isStandaloneStation: Boolean = false,
    onSignOut: (() -> Unit)? = null,
    onOpenMeatsPricing: () -> Unit = onOpenSettings,
    modifier: Modifier = Modifier
) {
    val enabledMeats = remember(config?.enabledCategoriesJson, config?.beefOnlyMode) {
        ButcheryPricing.resolveEnabledMeats(config)
    }
    val singleMeatOnly = enabledMeats.size == 1
    val singleMeatLabel = enabledMeats.firstOrNull().orEmpty()
    val butcheryTitle = config?.butcheryName?.takeIf(String::isNotBlank) ?: "Quick Sale - Butchery POS"
    val configuredPaymentMethods = remember(config?.paymentMethodsJson) {
        ButcheryPricing.parsePaymentMethods(config?.paymentMethodsJson)
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCutId by rememberSaveable { mutableStateOf<String?>(null) }
    var entryMode by rememberSaveable { mutableStateOf(ButcheryEntryMode.AMOUNT_KES) }
    var keypadInput by rememberSaveable { mutableStateOf("") }
    var showSignOutConfirm by remember { mutableStateOf(false) }

    val filteredCuts = remember(cuts, enabledMeats, searchQuery) {
        ButcheryPricing.filterCuts(
            cuts = cuts,
            enabledMeats = enabledMeats,
            searchQuery = searchQuery
        )
    }

    val selectedCut = remember(filteredCuts, cuts, enabledMeats, searchQuery, selectedCutId) {
        filteredCuts.firstOrNull { it.id == selectedCutId }
            ?: filteredCuts.firstOrNull()
            ?: if (searchQuery.isBlank()) {
                cuts.firstOrNull { cut ->
                    cut.active && enabledMeats.any { it.equals(cut.name, ignoreCase = true) }
                }
            } else {
                null
            }
    }

    LaunchedEffect(filteredCuts) {
        if (selectedCutId == null || filteredCuts.none { it.id == selectedCutId }) {
            selectedCutId = filteredCuts.firstOrNull()?.id
        }
    }

    val calculation = remember(keypadInput, entryMode, selectedCut) {
        val cutPrice = selectedCut?.pricePerKgKsh ?: 0
        when (entryMode) {
            ButcheryEntryMode.WEIGHT_KG -> {
                val weight = keypadInput.toDoubleOrNull() ?: 0.0
                ButcheryPricing.computeFromWeightKg(weight, cutPrice)
            }
            ButcheryEntryMode.AMOUNT_KES -> {
                val amount = keypadInput.toDoubleOrNull()?.toInt() ?: 0
                ButcheryPricing.computeFromAmountKsh(amount, cutPrice)
            }
        }
    }

    fun appendDigit(token: String) {
        when (token) {
            "CLR" -> keypadInput = ""
            "DEL" -> keypadInput = if (keypadInput.isNotEmpty()) keypadInput.dropLast(1) else ""
            "." -> {
                if (entryMode == ButcheryEntryMode.WEIGHT_KG && !keypadInput.contains(".")) {
                    keypadInput = if (keypadInput.isEmpty()) "0." else "$keypadInput."
                }
            }
            "+" -> {
                if (entryMode == ButcheryEntryMode.WEIGHT_KG) {
                    val next = ((keypadInput.toDoubleOrNull() ?: 0.0) + 0.5).coerceAtMost(500.0)
                    keypadInput = String.format(java.util.Locale.US, "%.2f", next)
                } else {
                    val next = ((keypadInput.toIntOrNull() ?: 0) + 50).coerceAtMost(500_000)
                    keypadInput = next.toString()
                }
            }
            else -> {
                if (keypadInput.length < 8) {
                    if (entryMode == ButcheryEntryMode.AMOUNT_KES && keypadInput == "0") {
                        keypadInput = token
                    } else {
                        keypadInput += token
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ButcheryPalette.SoftSurface)
    ) {
        // Emerald Top App Bar matching mockup
        Surface(color = ButcheryPalette.EmeraldHeader, shadowElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = if (isStandaloneStation) 16.dp else 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isStandaloneStation) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("butchery_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to main POS",
                            tint = Color.White
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Quick Sale - Butchery POS",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (singleMeatOnly) "$butcheryTitle · $singleMeatLabel Only" else butcheryTitle,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (canUndoLastSale) {
                    IconButton(
                        onClick = onUndoLastSale,
                        modifier = Modifier.testTag("butchery_undo_sale_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Undo last butchery sale",
                            tint = Color.White
                        )
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("butchery_header_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Butchery Settings",
                        tint = Color.White
                    )
                }
                if (onSignOut != null) {
                    IconButton(
                        onClick = { showSignOutConfirm = true },
                        modifier = Modifier.testTag("butchery_sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "Sign out",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        val searchAndChips: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search meats...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White,
                        focusedBorderColor = ButcheryPalette.EmeraldHeader,
                        unfocusedBorderColor = ButcheryPalette.KeypadBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("butchery_search_input")
                )
            }
        }

        val keypadAndPaymentSheet: @Composable () -> Unit = {
            // Bottom Keypad & Payment Sheet (Digital Scale Weight <-> KES Price Mode)
            Surface(
                color = Color.White,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                shadowElevation = 10.dp,
                border = BorderStroke(1.dp, ButcheryPalette.KeypadBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Big Value Display + Mode Switcher (Weight kg <-> Price KES)
                    Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (entryMode == ButcheryEntryMode.WEIGHT_KG) {
                                "${keypadInput.ifBlank { "0" }} kg"
                            } else {
                                "KES ${keypadInput.ifBlank { "0" }}"
                            },
                            fontSize = 27.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF0F172A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("butchery_keypad_display")
                        )
                        Text(
                            text = if (entryMode == ButcheryEntryMode.WEIGHT_KG) {
                                "Entering weight in kg · Tap to enter KES amount"
                            } else {
                                "Key in money sold (KES) · Tap M-Pesa or Cash to save"
                            },
                            fontSize = 10.sp,
                            color = ButcheryPalette.EmeraldHeader,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Surface(
                        onClick = {
                            entryMode = if (entryMode == ButcheryEntryMode.WEIGHT_KG) {
                                keypadInput = ""
                                ButcheryEntryMode.AMOUNT_KES
                            } else {
                                keypadInput = "1.0"
                                ButcheryEntryMode.WEIGHT_KG
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (entryMode == ButcheryEntryMode.AMOUNT_KES) {
                            ButcheryPalette.EmeraldHeader.copy(alpha = 0.14f)
                        } else {
                            Color(0xFFF1F5F9)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (entryMode == ButcheryEntryMode.AMOUNT_KES) ButcheryPalette.EmeraldHeader else ButcheryPalette.KeypadBorder
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("butchery_toggle_entry_mode")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (entryMode == ButcheryEntryMode.AMOUNT_KES) Icons.Default.LocalOffer else Icons.Default.Scale,
                                contentDescription = "Switch weight or KES price mode",
                                tint = if (entryMode == ButcheryEntryMode.AMOUNT_KES) ButcheryPalette.EmeraldHeader else Color(0xFF334155),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (entryMode == ButcheryEntryMode.AMOUNT_KES) "KES → kg" else "kg → KES",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (entryMode == ButcheryEntryMode.AMOUNT_KES) ButcheryPalette.EmeraldHeader else Color(0xFF334155)
                            )
                        }
                    }
                }

                // Quick Preset Chips (100, 150, 200, 300, 500 KES OR 0.25, 0.5, 1, 1.5, 2 kg)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (entryMode == ButcheryEntryMode.AMOUNT_KES) {
                        ButcheryPricing.quickAmountPresetsKsh.forEach { preset ->
                            val selectedPreset = keypadInput == preset.toString()
                            Surface(
                                onClick = { keypadInput = preset.toString() },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selectedPreset) ButcheryPalette.EmeraldHeader else Color(0xFFF1F5F9),
                                modifier = Modifier
                                    .height(32.dp)
                                    .testTag("butchery_preset_kes_$preset")
                            ) {
                                Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "KES $preset",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selectedPreset) Color.White else Color(0xFF1E293B)
                                    )
                                }
                            }
                        }
                    } else {
                        ButcheryPricing.quickWeightPresetsKg.forEach { preset ->
                            val selectedPreset = keypadInput == preset
                            Surface(
                                onClick = { keypadInput = preset },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selectedPreset) ButcheryPalette.EmeraldHeader else Color(0xFFF1F5F9),
                                modifier = Modifier
                                    .height(32.dp)
                                    .testTag("butchery_preset_kg_$preset")
                            ) {
                                Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "$preset kg",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selectedPreset) Color.White else Color(0xFF1E293B)
                                    )
                                }
                            }
                        }
                    }
                }

                // Numeric Keypad Grid (4 rows x 4 cols compact & 48dp accessible)
                val rows = listOf(
                    listOf("1", "2", "3", "+"),
                    listOf("4", "5", "6", "CLR"),
                    listOf("7", "8", "9", if (entryMode == ButcheryEntryMode.WEIGHT_KG) "kg" else "KES"),
                    listOf(".", "0", "00", "DEL")
                )
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    rows.forEach { rowTokens ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowTokens.forEach { token ->
                                val isDisabledDot = token == "." && entryMode == ButcheryEntryMode.AMOUNT_KES
                                val isModeIndicator = token == "kg" || token == "KES"
                                val keyTag = when (token) {
                                    "CLR" -> "butchery_key_clr"
                                    "DEL" -> "butchery_key_del"
                                    "." -> "butchery_key_dot"
                                    "+" -> "butchery_key_plus"
                                    "kg", "KES" -> "butchery_key_mode"
                                    else -> "butchery_key_$token"
                                }
                                Surface(
                                    onClick = {
                                        when {
                                            isDisabledDot -> Unit
                                            isModeIndicator -> {
                                                entryMode = if (entryMode == ButcheryEntryMode.WEIGHT_KG) {
                                                    keypadInput = ""
                                                    ButcheryEntryMode.AMOUNT_KES
                                                } else {
                                                    keypadInput = "1.0"
                                                    ButcheryEntryMode.WEIGHT_KG
                                                }
                                            }
                                            else -> appendDigit(token)
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isModeIndicator) Color(0xFFE8F5EE) else Color(0xFFF8FAFC),
                                    border = BorderStroke(1.dp, ButcheryPalette.KeypadBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                        .testTag(keyTag)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (token == "DEL") {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.Backspace,
                                                contentDescription = "Backspace",
                                                tint = Color(0xFF334155),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        } else {
                                            Text(
                                                text = token,
                                                fontSize = if (token == "CLR" || isModeIndicator) 12.sp else 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = when {
                                                    isDisabledDot -> Color(0xFFCBD5E1)
                                                    isModeIndicator -> ButcheryPalette.EmeraldHeader
                                                    else -> Color(0xFF0F172A)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Live Calculation Banner
                if (selectedCut != null && selectedCut.pricePerKgKsh <= 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFFEF3C7),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Set ${selectedCut.name} price/kg in Settings first",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF92400E),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("butchery_calculation_banner")
                            )
                            OutlinedButton(
                                onClick = onOpenMeatsPricing,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Color(0xFFB45309)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("butchery_set_price_button")
                            ) {
                                Text(
                                    text = "Set Price",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF92400E)
                                )
                            }
                        }
                    }
                } else {
                    val conversionText = if (selectedCut != null && calculation.isValid) {
                        val kgText = ButcheryPricing.formatWeightKg(calculation.weightGrams)
                        val kesText = ButcheryPricing.formatKsh(calculation.totalKsh)
                        if (entryMode == ButcheryEntryMode.WEIGHT_KG) {
                            "$kgText = $kesText"
                        } else {
                            "$kesText = $kgText (${calculation.weightGrams} g) @ KES ${selectedCut.pricePerKgKsh}/kg"
                        }
                    } else {
                        "Enter weight (kg) or amount (KES)"
                    }
                    Text(
                        text = conversionText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF0F172A),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .testTag("butchery_calculation_banner")
                    )
                }

                // Direct Payment Mode Buttons (NO STK PUSH — cashier picks from configured methods)
                val canRecord = selectedCut != null && selectedCut.pricePerKgKsh > 0 && calculation.isValid
                val methodRows = remember(configuredPaymentMethods) { configuredPaymentMethods.chunked(2) }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    var methodOffset = 0
                    methodRows.forEach { rowMethods ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowMethods.forEach { methodLabel ->
                                val idx = methodOffset++
                                val isMpesa = ButcheryPricing.isMpesaPayment(methodLabel)
                                val isCash = ButcheryPricing.isCashPayment(methodLabel)
                                val buttonColor = when {
                                    isMpesa -> ButcheryPalette.EmeraldHeader
                                    isCash -> ButcheryPalette.SlateButton
                                    idx % 2 == 0 -> Color(0xFF0F766E)
                                    else -> Color(0xFFB45309)
                                }
                                val buttonIcon = when {
                                    isMpesa || methodLabel.contains("airtel", ignoreCase = true) ||
                                        methodLabel.contains("pochi", ignoreCase = true) ||
                                        methodLabel.contains("till", ignoreCase = true) -> Icons.Default.Smartphone
                                    methodLabel.contains("card", ignoreCase = true) -> Icons.Default.CreditCard
                                    methodLabel.contains("bank", ignoreCase = true) -> Icons.Default.AccountBalance
                                    else -> Icons.Default.Payments
                                }
                                val buttonTag = when {
                                    isMpesa -> "butchery_pay_mpesa_button"
                                    isCash -> "butchery_pay_cash_button"
                                    else -> "butchery_pay_method_$idx"
                                }
                                val storedMethod = when {
                                    isMpesa -> "mpesa"
                                    isCash -> "cash"
                                    else -> methodLabel
                                }
                                Button(
                                    onClick = {
                                        val cut = selectedCut ?: return@Button
                                        onRecordSale(
                                            cut,
                                            calculation.weightGrams,
                                            calculation.totalKsh,
                                            storedMethod,
                                            if (entryMode == ButcheryEntryMode.AMOUNT_KES) "amount" else "weight"
                                        )
                                        keypadInput = ""
                                    },
                                    enabled = canRecord,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = buttonColor,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag(buttonTag)
                                ) {
                                    Icon(buttonIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = methodLabel,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (rowMethods.size == 1 && configuredPaymentMethods.size > 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (maxHeight < 520.dp) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        searchAndChips()
                    }
                    if (filteredCuts.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "No matching meat cuts. Check Butchery Settings to add or enable cuts.",
                                    color = Color(0xFF64748B),
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                                if (searchQuery.isBlank()) {
                                    androidx.compose.material3.OutlinedButton(
                                        onClick = onOpenSettings,
                                        modifier = Modifier.testTag("butchery_empty_open_settings_button")
                                    ) {
                                        Text("Open Butchery Settings")
                                    }
                                }
                            }
                        }
                    } else {
                        items(filteredCuts, key = { it.id }) { cut ->
                            val isSelected = selectedCut?.id == cut.id
                            ButcheryCutTile(
                                cut = cut,
                                isSelected = isSelected,
                                onClick = { selectedCutId = cut.id }
                            )
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(modifier = Modifier.padding(top = 4.dp)) {
                            keypadAndPaymentSheet()
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        searchAndChips()
                        if (filteredCuts.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "No matching meat cuts. Check Butchery Settings to add or enable cuts.",
                                    color = Color(0xFF64748B),
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                                if (searchQuery.isBlank()) {
                                    Spacer(Modifier.height(10.dp))
                                    androidx.compose.material3.OutlinedButton(
                                        onClick = onOpenSettings,
                                        modifier = Modifier.testTag("butchery_empty_open_settings_button")
                                    ) {
                                        Text("Open Butchery Settings")
                                    }
                                }
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(filteredCuts, key = { it.id }) { cut ->
                                    val isSelected = selectedCut?.id == cut.id
                                    ButcheryCutTile(
                                        cut = cut,
                                        isSelected = isSelected,
                                        onClick = { selectedCutId = cut.id }
                                    )
                                }
                            }
                        }
                    }
                    keypadAndPaymentSheet()
                }
            }
        }
    }

    if (showSignOutConfirm && onSignOut != null) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text("Sign out of Butchery POS?", fontWeight = FontWeight.Bold) },
            text = { Text("This will return this device to the CounterPOS sign-in screen.") },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutConfirm = false
                        onSignOut()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFB42318),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("butchery_confirm_sign_out_button")
                ) {
                    Text("Sign Out", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ButcheryCutTile(
    cut: ButcheryCutEntity,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) ButcheryPalette.EmeraldSelected else Color.White
        ),
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) ButcheryPalette.EmeraldHeader else ButcheryPalette.KeypadBorder
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 3.dp else 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("butchery_cut_card_${cut.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = ButcheryPalette.EmeraldHeader,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White,
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) Color.White.copy(alpha = 0.9f) else ButcheryPalette.KeypadBorder
                    ),
                    modifier = Modifier.size(56.dp)
                ) {
                    ButcheryCutImage(
                        iconKey = cut.iconKey,
                        photoUri = cut.photoUri,
                        contentDescription = cut.name,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
                Text(
                    text = cut.name,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) Color.White else Color(0xFF0F172A),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (cut.pricePerKgKsh > 0) "KES ${cut.pricePerKgKsh}/kg" else "Set price",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = when {
                        cut.pricePerKgKsh <= 0 && isSelected -> Color(0xFFFEF3C7)
                        cut.pricePerKgKsh <= 0 -> Color(0xFFB45309)
                        isSelected -> Color.White.copy(alpha = 0.92f)
                        else -> Color(0xFF475569)
                    },
                    maxLines = 1
                )
                if (cut.stockGrams > 0) {
                    Text(
                        text = ButcheryPricing.formatWeightKg(cut.stockGrams, decimals = 1) + " left",
                        fontSize = 9.sp,
                        color = if (isSelected) Color.White.copy(alpha = 0.85f) else ButcheryPalette.EmeraldHeader,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
