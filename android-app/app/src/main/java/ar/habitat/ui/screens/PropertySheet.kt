package ar.habitat.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.data.MockData
import ar.habitat.model.Property
import ar.habitat.ui.components.HabitatButton
import ar.habitat.ui.components.SheetDragHandle
import ar.habitat.ui.components.SheetHeader
import ar.habitat.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PropertySheet(
    property: Property?,
    locked: Boolean,
    onClose: () -> Unit,
    onSubmit: suspend (name: String, address: String, roomsText: String, roomCount: Int) -> String,
    /** Ambientes elegibles: los del plano cargado si el backend los publica. */
    roomOptions: List<String> = MockData.roomOptions,
) {
    val sheetKey = property?.id ?: "new"
    var name by rememberSaveable(sheetKey) { mutableStateOf(property?.name.orEmpty()) }
    var address by rememberSaveable(sheetKey) { mutableStateOf(property?.address.orEmpty()) }
    var roomsText by rememberSaveable(sheetKey) {
        mutableStateOf(property?.rooms?.joinToString("\n") ?: roomOptions.take(3).joinToString("\n"))
    }
    var roomCount by rememberSaveable(sheetKey) { mutableIntStateOf((property?.rooms?.size ?: 3).coerceAtMost(roomOptions.size)) }
    var error by rememberSaveable(sheetKey) { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var savedSuccessfully by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp)),
        containerColor = HabitatTheme.colors.surface,
        dragHandle = { SheetDragHandle() },
    ) {
        PropertySheetBody(
            isEditing = property != null,
            name = name,
            address = address,
            roomsText = roomsText,
            roomOptions = roomOptions,
            error = error,
            feedback = if (saving) "Guardando…" else if (savedSuccessfully) "Propiedad guardada." else "",
            locked = locked || saving,
            onNameChange = { name = it; savedSuccessfully = false },
            onAddressChange = { address = it; savedSuccessfully = false },
            onRoomsTextChange = { roomsText = it; savedSuccessfully = false },
            onRoomCountChange = { roomCount = it.coerceIn(0, roomOptions.size) },
            onClose = onClose,
            onSave = {
                if (!saving) scope.launch {
                    saving = true
                    savedSuccessfully = false
                    try {
                        error = onSubmit(name, address, roomsText, roomCount)
                        savedSuccessfully = error.isBlank()
                    } finally {
                        saving = false
                    }
                }
            },
        )
    }
}

@Composable
private fun PropertySheetBody(
    isEditing: Boolean,
    name: String,
    address: String,
    roomsText: String,
    roomOptions: List<String>,
    error: String,
    locked: Boolean,
    onNameChange: (String) -> Unit,
    onAddressChange: (String) -> Unit,
    onRoomsTextChange: (String) -> Unit,
    onRoomCountChange: (Int) -> Unit,
    onClose: () -> Unit,
    onSave: () -> Unit,
    feedback: String = "",
) {
    // El contenido scrollea y la barra de guardado queda fija abajo: el botón siempre se ve y no tapa el último campo.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(start = Spacing.screen, end = Spacing.screen, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            SheetHeader(
                title = stringResource(if (isEditing) R.string.sheet_edit_property else R.string.sheet_create_property),
                eyebrow = stringResource(R.string.sheet_local_config),
                onClose = onClose,
            )

            PropertyField(
                label = stringResource(R.string.sheet_name_label),
                value = name,
                placeholder = stringResource(R.string.sheet_name_placeholder),
                enabled = !locked,
                singleLine = true,
                onValueChange = onNameChange,
                error = if (error.isNotBlank() && name.trim().length !in 3..60) "Escribí un nombre de 3–60 caracteres." else "",
            )

            PropertyField(
                label = stringResource(R.string.sheet_address_label),
                value = address,
                placeholder = stringResource(R.string.sheet_address_placeholder),
                enabled = !locked,
                singleLine = true,
                onValueChange = onAddressChange,
                error = if (error.isNotBlank() && address.trim().length !in 5..120) "Escribí una dirección de 5–120 caracteres." else "",
            )

            val selectedRooms = roomsText.lines().filter { it.isNotBlank() }
            RoomsPicker(
                roomOptions = roomOptions,
                selectedRooms = selectedRooms,
                enabled = !locked,
                onChange = { next ->
                    onRoomsTextChange(next.joinToString("\n"))
                    onRoomCountChange(next.size)
                },
            )
        }

        HorizontalDivider(color = HabitatTheme.colors.dividerSoft)
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = Spacing.screen, end = Spacing.screen, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            if (error.isNotBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = HabitatTheme.colors.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = HabitatTheme.colors.onErrorContainer,
                        modifier = Modifier.padding(Spacing.md),
                    )
                }
            }
            if (feedback.isNotBlank()) {
                Text(feedback, style = MaterialTheme.typography.bodyMedium, color = HabitatTheme.colors.onSurface)
            }
            HabitatButton(
                text = stringResource(R.string.sheet_save_cta),
                onClick = onSave,
                enabled = !locked,
                icon = Icons.Outlined.Save,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private const val MAX_ROOMS = 10

/**
 * Selección de ambientes: rótulo con contador y chips que se acomodan en filas. El texto de ayuda o de error aparece
 * solo cuando hace falta (nada seleccionado, tope alcanzado o ambientes que ya no existen en el plano).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomsPicker(
    roomOptions: List<String>,
    selectedRooms: List<String>,
    enabled: Boolean,
    onChange: (List<String>) -> Unit,
) {
    val unavailable = selectedRooms.filter { it !in roomOptions }
    val message = when {
        unavailable.isNotEmpty() -> stringResource(R.string.sheet_rooms_unavailable)
        selectedRooms.isEmpty() -> stringResource(R.string.sheet_rooms_min)
        selectedRooms.size >= MAX_ROOMS -> stringResource(R.string.sheet_rooms_max)
        else -> ""
    }
    val invalid = unavailable.isNotEmpty() || selectedRooms.isEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = stringResource(R.string.sheet_rooms_label),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = HabitatTheme.colors.textLabel,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = pluralStringResource(R.plurals.sheet_rooms_selected, selectedRooms.size, selectedRooms.size),
                style = MaterialTheme.typography.labelMedium,
                color = if (invalid) MaterialTheme.colorScheme.error else HabitatTheme.colors.textMuted,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            (roomOptions + unavailable).forEach { room ->
                val checked = room in selectedRooms
                val available = room in roomOptions
                FilterChip(
                    selected = checked,
                    enabled = enabled && (checked || (available && selectedRooms.size < MAX_ROOMS)),
                    onClick = { onChange(if (checked) selectedRooms - room else selectedRooms + room) },
                    label = { Text(room, style = MaterialTheme.typography.labelLarge, maxLines = 1) },
                    leadingIcon = if (checked) {
                        { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = HabitatTheme.colors.surfaceContainerLowest,
                        labelColor = HabitatTheme.colors.onSurface,
                        selectedContainerColor = if (available) HabitatTheme.colors.primarySoft else HabitatTheme.colors.errorContainer,
                        selectedLabelColor = if (available) HabitatTheme.colors.primary else HabitatTheme.colors.onErrorContainer,
                        selectedLeadingIconColor = if (available) HabitatTheme.colors.primary else HabitatTheme.colors.onErrorContainer,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = checked,
                        borderColor = HabitatTheme.colors.outline,
                        selectedBorderColor = if (available) HabitatTheme.colors.primary else HabitatTheme.colors.error,
                    ),
                )
            }
        }
        if (message.isNotEmpty()) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (invalid) MaterialTheme.colorScheme.error else HabitatTheme.colors.textMuted,
            )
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
    error: String = "",
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
            color = HabitatTheme.colors.textLabel,
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = FieldTextStyle,
            isError = error.isNotBlank(),
            supportingText = if (error.isNotBlank()) { { Text(error) } } else null,
            enabled = enabled,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 5,
            shape = MaterialTheme.shapes.small,
            placeholder = {
                if (placeholder.isNotBlank()) {
                    Text(text = placeholder, style = MaterialTheme.typography.bodyLarge, color = HabitatTheme.colors.placeholder)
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
