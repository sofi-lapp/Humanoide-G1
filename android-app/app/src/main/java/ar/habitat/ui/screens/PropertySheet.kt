package ar.habitat.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.R
import ar.habitat.data.MockData
import ar.habitat.model.Property
import ar.habitat.ui.components.HabitatButton
import ar.habitat.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PropertySheet(
    property: Property?,
    locked: Boolean,
    onClose: () -> Unit,
    onSubmit: (name: String, address: String, roomsText: String, roomCount: Int) -> String,
    /** Ambientes elegibles: los del plano cargado si el backend los publica. */
    roomOptions: List<String> = MockData.roomOptions,
) {
    val sheetKey = property?.id ?: "new"
    var name by rememberSaveable(sheetKey) { mutableStateOf(property?.name.orEmpty()) }
    var address by rememberSaveable(sheetKey) { mutableStateOf(property?.address.orEmpty()) }
    var roomsText by rememberSaveable(sheetKey) {
        mutableStateOf(property?.rooms?.joinToString("\n") ?: "Living\nCocina\nDormitorio\nBaño")
    }
    var roomCount by rememberSaveable(sheetKey) { mutableIntStateOf((property?.rooms?.size ?: 3).coerceAtMost(roomOptions.size)) }
    var error by rememberSaveable(sheetKey) { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = HabitatTheme.colors.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 14.dp, bottom = 10.dp)
                    .size(width = 44.dp, height = 6.dp)
                    .clip(CircleShape)
                    .background(HabitatTheme.colors.dragHandle),
            )
        },
    ) {
        PropertySheetBody(
            isEditing = property != null,
            name = name,
            address = address,
            roomsText = roomsText,
            roomCount = roomCount,
            roomOptions = roomOptions,
            error = error,
            locked = locked,
            onNameChange = { name = it },
            onAddressChange = { address = it },
            onRoomsTextChange = { roomsText = it },
            onRoomCountChange = { roomCount = it.coerceIn(1, roomOptions.size) },
            onClose = onClose,
            onSave = { error = onSubmit(name, address, roomsText, roomCount) },
        )
    }
}

@Composable
private fun PropertySheetBody(
    isEditing: Boolean,
    name: String,
    address: String,
    roomsText: String,
    roomCount: Int,
    roomOptions: List<String>,
    error: String,
    locked: Boolean,
    onNameChange: (String) -> Unit,
    onAddressChange: (String) -> Unit,
    onRoomsTextChange: (String) -> Unit,
    onRoomCountChange: (Int) -> Unit,
    onClose: () -> Unit,
    onSave: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.sheet_local_config).uppercase(),
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.65.sp,
                    color = HabitatTheme.colors.textSubtle,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        if (isEditing) R.string.sheet_edit_property else R.string.sheet_create_property,
                    ),
                    fontSize = 24.sp,
                    lineHeight = 29.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.8).sp,
                    color = HabitatTheme.colors.onSurface,
                )
            }
            Surface(
                onClick = onClose,
                shape = CircleShape,
                color = HabitatTheme.colors.iconContainerMuted,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = HabitatTheme.colors.iconSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        PropertyField(
            label = stringResource(R.string.sheet_name_label),
            value = name,
            placeholder = stringResource(R.string.sheet_name_placeholder),
            enabled = !locked,
            singleLine = true,
            onValueChange = onNameChange,
        )

        PropertyField(
            label = stringResource(R.string.sheet_address_label),
            value = address,
            placeholder = stringResource(R.string.sheet_address_placeholder),
            enabled = !locked,
            singleLine = true,
            onValueChange = onAddressChange,
        )

        // Prevención de errores: se ven los ambientes válidos antes de guardar, no al iniciar la inspección.
        Text(
            text = stringResource(
                if (isEditing) R.string.sheet_rooms_available_edit else R.string.sheet_rooms_available_new,
                roomOptions.joinToString(", "),
            ),
            fontSize = 12.sp,
            color = HabitatTheme.colors.textMuted,
        )

        if (isEditing) {
            PropertyField(
                label = stringResource(R.string.sheet_rooms_label),
                value = roomsText,
                placeholder = "",
                enabled = !locked,
                singleLine = false,
                onValueChange = onRoomsTextChange,
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.sheet_room_count_label),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = HabitatTheme.colors.textLabel,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.sheet_room_count_hint),
                        fontSize = 11.sp,
                        color = HabitatTheme.colors.textMuted,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = HabitatTheme.colors.surfaceContainerLowest,
                    border = BorderStroke(1.dp, HabitatTheme.colors.cardBorderAlt),
                ) {
                    Row(
                        modifier = Modifier.padding(1.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        val canDec = !locked && roomCount > 1
                        val canInc = !locked && roomCount < roomOptions.size
                        CounterButton(
                            icon = Icons.Outlined.Remove,
                            contentDescription = "Quitar ambiente",
                            enabled = canDec,
                            color = HabitatTheme.colors.dividerSoft,
                            onClick = { onRoomCountChange(roomCount - 1) },
                        )
                        Text(
                            text = roomCount.toString(),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = HabitatTheme.colors.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(22.dp),
                        )
                        CounterButton(
                            icon = Icons.Outlined.Add,
                            contentDescription = "Agregar ambiente",
                            enabled = canInc,
                            color = HabitatTheme.colors.accent,
                            onClick = { onRoomCountChange(roomCount + 1) },
                        )
                    }
                }
            }
        }

        HabitatButton(
            text = stringResource(R.string.sheet_save_cta),
            onClick = onSave,
            enabled = !locked,
            icon = Icons.Outlined.Save,
            modifier = Modifier.fillMaxWidth(),
        )

        if (error.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = HabitatTheme.colors.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = error,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = HabitatTheme.colors.onErrorContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun PropertyField(
    label: String,
    value: String,
    placeholder: String,
    enabled: Boolean,
    singleLine: Boolean,
    onValueChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = HabitatTheme.colors.textLabel,
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 5,
            shape = RoundedCornerShape(12.dp),
            placeholder = {
                if (placeholder.isNotBlank()) {
                    Text(text = placeholder, fontSize = 14.sp, color = HabitatTheme.colors.placeholder)
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = HabitatTheme.colors.surfaceContainerLowest,
                unfocusedContainerColor = HabitatTheme.colors.surfaceContainerLowest,
                disabledContainerColor = HabitatTheme.colors.surfaceContainerLowest.copy(alpha = 0.7f),
                focusedBorderColor = HabitatTheme.colors.primary,
                unfocusedBorderColor = HabitatTheme.colors.outline,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// Botón +/- del contador: área táctil de 48dp con el cuadro visible de 34dp
@Composable
private fun CounterButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    color: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(color.copy(alpha = if (enabled) 1f else 0.35f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = HabitatTheme.colors.ink,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Preview(name = "Crear propiedad", showBackground = true)
@Composable
private fun CreatePropertyPreview() {
    HabitatTheme {
        Surface(color = HabitatTheme.colors.surface) {
            PropertySheetBody(
                isEditing = false,
                name = "",
                address = "",
                roomsText = "",
                roomCount = 3,
                roomOptions = MockData.roomOptions,
                error = "",
                locked = false,
                onNameChange = {},
                onAddressChange = {},
                onRoomsTextChange = {},
                onRoomCountChange = {},
                onClose = {},
                onSave = {},
            )
        }
    }
}

@Preview(name = "Editar propiedad", showBackground = true)
@Composable
private fun EditPropertyPreview() {
    val prop = MockData.createDemoState().properties.first()
    HabitatTheme {
        Surface(color = HabitatTheme.colors.surface) {
            PropertySheetBody(
                isEditing = true,
                name = prop.name,
                address = prop.address,
                roomsText = prop.rooms.joinToString("\n"),
                roomCount = prop.rooms.size,
                roomOptions = MockData.roomOptions,
                error = "",
                locked = false,
                onNameChange = {},
                onAddressChange = {},
                onRoomsTextChange = {},
                onRoomCountChange = {},
                onClose = {},
                onSave = {},
            )
        }
    }
}
