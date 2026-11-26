# DESIGN.md: sistema de diseño de Habitat Inspection

Fuente de verdad visual de la app Android (Compose) que supervisa al Unitree G1. Documenta lo que YA existe en `ui/theme/*` y `ui/components/*`; no se inventan colores ni estilos nuevos. Si algo no está acá, primero se agrega al tema, después se usa.

Regla de oro: **nada de `Color(0x…)`, `fontSize` ni `RoundedCornerShape(n.dp)` sueltos en pantallas.** Todo sale de `HabitatTheme.colors`, `MaterialTheme.typography` y la escala de abajo.

## 1. Principios

1. **Una acción primaria por zona.** Un solo `HabitatButton` Primary por tarjeta/hoja; el resto es Secondary o texto.
2. **Seguridad siempre a mano.** Parada global (`GlobalStopBar`) y alertas críticas nunca quedan tapadas, scrolleadas fuera de alcance ni detrás de un diálogo no crítico.
3. **Jerarquía clara:** título > valor > caption. Un solo elemento "protagonista" por tarjeta.
4. **Sin solapes ni recortes.** Texto, íconos y chips no se pisan; el contenido crece, no se corta.
5. **Cero scroll horizontal.** Lo que no entra se reacomoda (fila a columna) o pasa a otra línea.
6. **Funciona con fuente 1.5x.** Se prueba siempre a 1.0, 1.3 y 1.5.
7. **Paridad claro/oscuro.** Mismos roles, mismos tokens; nunca un gris claro reutilizado en oscuro.
8. **El color nunca va solo:** estado = color + ícono + texto (ref: "Color Only", WCAG).

## 2. Tokens

### 2.1 Color (`HabitatTheme.colors.<rol>`)

Se nombran por rol, no por tono. Hex sacados de `theme/Color.kt`.

| Rol | Token | Claro | Oscuro |
|---|---|---|---|
| Fondo de pantalla | `surface` | `#F7F9FB` | `#0F1417` |
| Tarjeta | `surfaceContainerLowest` | `#FFFFFF` | `#171D21` |
| Superficie secundaria | `surfaceContainer` | `#EEF1F3` | `#1E2529` |
| Acción primaria | `primary` / `onPrimary` | `#315D75` / `#FFFFFF` | `#9CCBE4` / `#003548` |
| Contenedor de marca | `primaryContainer` / `onPrimaryContainer` | `#CFE6F1` / `#0A3549` | `#1F4A5F` |
| Acento | `accent` / `accentStrong` | `#6D91A3` / `#456F84` | `#7FA5B8` / `#7FA9BE` |
| Texto principal | `onSurface` / `ink` | `#191C1E` / `#101820` | `#E1E4E6` |
| Texto secundario | `onSurfaceVariant` / `textMuted` | `#43474A` / `#56626A` | `#C3C8CB` / `#AAB5BB` |
| Borde de tarjeta | `cardBorder` | `#CDD3D6` | `#353E44` |
| Divisor | `divider` | `#D9DEE1` | `#2C343A` |
| Deshabilitado | `disabledContainer` / `onDisabled` | `#E1E3E5` / `#8D9194` | ver `Color.kt` |
| Hero (oscuro en ambos modos) | `heroSurface` / `onHero` | `#101820` / `#FFFFFF` | `#1B2731` |
| Éxito / OK | `successContainer` / `onSuccessContainer` | `#D7E8F2` / `#204E66` | `#1D3B4A` |
| Advertencia | `warning` / `warningContainer` / `onWarningContainer` | `#E7B84B` / `#FFE7B2` / `#6C4A00` | `#E7B84B` / `#4A3700` |
| Error | `error` / `errorContainer` / `onErrorContainer` | `#BA1A1A` / `#FFDAD6` / `#93000A` | `#FFB4AB` / `#5C1A16` |
| Crítico | `critical` / `onCritical` | `#9F3029` / `#FFFFFF` | `#9F3029` |
| Peligro (botón Danger) | `danger` / `onDanger` | `#BA1A1A` / `#FFFFFF` | `#BA1A1A` / `#FFFFFF` (rojo saturado también en oscuro, contraste 6.5:1; nunca el `error` pálido) |

Notas: en esta paleta el "éxito" es azul-petróleo (no verde). Es decisión de marca: se respeta y se refuerza con ícono de check + texto. Los banners usan sus pares `*Banner` / `*BorderSoft`. `map.*` es exclusivo de `FloorMap`.

Reglas: texto normal contra su fondo >= 4.5:1; textos muy tenues (`textHint`, `iconNeutral`) solo decorativos, nunca para información necesaria.

### 2.2 Tipografía (`MaterialTheme.typography.<rol>`, `FontFamily.SansSerif`)

| Rol | sp / peso | Cuándo |
|---|---|---|
| `headlineMedium` | 24 ExtraBold | Título principal de pantalla u hoja |
| `headlineSmall` | 20 ExtraBold | Título de diálogo, porcentaje, punto actual |
| `titleLarge` | 20 SemiBold | Título de la `TopBar` |
| `titleMedium` | 16 ExtraBold | Valor de métrica, título de tarjeta destacada, texto de campos (`FieldTextStyle`) |
| `titleSmall` | 14 ExtraBold | Título de tarjeta común, valor de telemetría |
| `bodyLarge` | 14 Normal | Lectura principal |
| `bodyMedium` | 13 Normal | Lectura secundaria |
| `bodySmall` | 12 Normal | Caption, ayuda, metadatos |
| `labelLarge` | 13 SemiBold | Texto de botón |
| `labelMedium` | 12 SemiBold | Eyebrow / rótulo de sección (solo si aporta información) |
| `labelSmall` | 11 Bold | Chip, estado, rótulo de métrica |

- Solo se permite `.copy()` para peso o color; nunca para cambiar tamaño.
- Mínimo 12 sp para texto que se lee; 11 sp solo rótulos cortos (ref: "Font Size Scale": escala consistente, sin tamaños arbitrarios).
- Siempre `sp`, nunca `dp`, y nunca desactivar el escalado de fuente.

### 2.3 Espaciado (grilla 4/8)

| Token | dp | Uso |
|---|---|---|
| `xs` | 4 | Entre ícono y texto pegado, padding de chips |
| `sm` | 8 | Gap entre ítems de una misma fila/grupo (el más usado en `spacedBy`) |
| `md` | 12 | Padding interno de tarjeta compacta, gap entre tarjetas hermanas |
| `lg` | 16 | **Gutter de pantalla** y padding interno estándar de tarjeta |
| `xl` | 20-24 | Gutter de hojas/diálogos, gap entre secciones |
| `2xl` | 32 | Separación de bloques grandes, estados vacíos |

Valores a normalizar: 5, 6, 10, 14, 15, 18, 19, 22 dp (ver sección de inconsistencias). Entre botones o zonas tocables siempre >= 8 dp (ref: "Touch Spacing").

### 2.4 Radios (`MaterialTheme.shapes`)

| Token | dp | Uso |
|---|---|---|
| `small` | 12 | Chips, campos, banners chicos |
| `medium` | 16 | **Tarjetas** y métricas (el más usado) |
| `large` | 24 | Hero y tarjetas protagonistas |
| `extraLarge` | 28 | Hojas inferiores (solo esquinas superiores) y diálogos |
| `CircleShape` | pill | Botones y pills de estado |

Preferir `MaterialTheme.shapes.*` antes que `RoundedCornerShape(n.dp)`.

### 2.5 Bordes, elevación e íconos

- Borde estándar: `BorderStroke(1.dp, cardBorder)`; de estado: `warningBorderSoft`, `errorBorderSoft`. 2 dp solo para foco/selección.
- Elevación: la jerarquía se hace con borde + superficie, no con sombras. Tarjeta `shadowElevation = 1.dp`; botón 1 dp (0 deshabilitado/presionado). Sombras >= 6 dp solo en overlays (diálogos, hojas).
- Íconos: 16 (inline en texto), 18 (acciones), 22 (banners y filas), 24 (TopBar), 40-48 (contenedor de ícono/hero). Decorativos con `contentDescription = null`; ícono que se toca lleva descripción.

## 3. Componentes

| Componente | Cuándo usarlo | Reglas |
|---|---|---|
| `HabitatButton` (`ButtonTone.Primary`) | Acción principal de la zona | Una por zona. Alto mín. 48 dp, forma pill, `labelLarge` |
| `HabitatButton` (`Secondary`) | Alternativa o cancelar | Outline `outline`; nunca dos Primary juntos |
| `HabitatButton` (`Danger`) | Detener, abortar, acciones irreversibles | Siempre detrás de `ConfirmationDialog` salvo parada de emergencia |
| Texto/link | Acción terciaria ("Ver detalle") | `primary`, sin contenedor, área tocable >= 48 dp |
| `MetricCard` | Un valor + rótulo (batería, tiempo) | `MetricTone` Normal/Warning/Error; con fuente grande usar `inline = true`; reserva 2 líneas de rótulo para que todas midan igual |
| `TelemetryMetricsRow` / `TelemetryGrid` | Telemetría resumida / completa | Cambian a columnas con fuente > 1.2x |
| `StatusPill` / chips | Estado corto o filtro | `labelSmall`, alto mín. 30 dp visual pero zona tocable de 48 dp |
| `ConfirmationDialog` (`HabitatDialogShell`, `HabitatAlertDialog`) | **Único** camino para confirmar | Prohibido `AlertDialog` crudo. Título = verbo + objeto, botones con verbo concreto ("Detener inspección" / "Seguir"), ref: "Confirmation Dialogs" |
| `ActionErrorBanner` / `OfflineCacheBanner` | Falla de una acción / sin conexión | Cerca del problema, con ícono + texto + salida ("Reintentar"), ref: "Error Recovery" |
| `NextActionBanner` | Qué sigue en el flujo | Máx. uno visible; lleva la acción primaria |
| `RecoveryCard` / `ClearPathCard` | Recuperación tras incidente | Pasos claros, una acción primaria |
| `OperatorControls` / `GlobalStopBar` | Control manual y parada | Apilan botones con fuente > 1.15x; la parada no se oculta jamás |
| `InspectionProgressHeader` | Avance de la inspección | Porcentaje `headlineSmall` + barra `accentStrong` sobre `progressTrack` |
| `AutoFitText` | Valores numéricos que no deben cortarse | Último recurso; antes reacomodar el layout |
| `ChoiceField` | Selección de una opción | Etiqueta visible siempre, nunca solo placeholder |

**Tarjetas.** Superficie `surfaceContainerLowest`, radio 16, borde 1 dp, padding 16. Hermanas en una fila: mismo alto (`IntrinsicSize` solo si es imprescindible, mejor alto mínimo común) y mismo padding. Cuerpo: título > valor > caption.

**Estados vacíos:** ilustración o ícono grande en `iconContainer` + título + una línea de ayuda + acción ("Crear la primera propiedad"), ref: "Empty States". Nunca pantalla en blanco.

**Carga:** el progreso va DENTRO del botón (`loading = true`, deshabilita y evita doble toque); nunca un spinner flotante suelto (ref: "Loading Buttons"). Para listas, esqueleto con `progressTrack`.

**Éxito:** confirmación breve y visible (check + texto), nunca silenciosa (ref: "Success Feedback").

## 4. Jerarquía y texto

- Sentence case y **todo texto visible empieza en mayúscula** ("Iniciar inspección", no "iniciar inspección" ni "INICIAR INSPECCIÓN").
- Eyebrow (`labelMedium`) solo si agrega información que el título no tiene; si repite el título, se borra.
- Captions: máximo 2 líneas (`maxLines = 2`, `Ellipsis`), con el dato clave al principio.
- Sin disclaimers tipo "simulado" / "demo" en la UI de producción; el modo simulador vive únicamente en `SimulatorPanel`.
- Voseo rioplatense en todo: "Elegí", "Revisá", "Tocá". Frases cortas, verbo primero. Mensajes de error: qué pasó + qué hacer.
- Un rótulo nunca se corta por la mitad de una palabra: reacomodar o abreviar con criterio, no `softWrap = false`.

## 5. Adaptabilidad

- **Fuente 1.3x / 1.5x:** filas de 2+ elementos se convierten en columna (umbrales actuales: `fontScale > 1.15f` en `OperatorControls`, `> 1.2f` en `TelemetryGrid`; unificar en un solo helper). Las alturas son `defaultMinSize`/`heightIn(min)`, nunca `height` fijo con texto adentro.
- Nunca partir palabras; `maxLines` + `Ellipsis` solo para texto secundario, jamás para valores ni acciones.
- Un solo scroll vertical por pantalla; sin `horizontalScroll` ni scroll anidado (ref: "Avoid nested scroll containers", "Horizontal Scroll").
- Zonas tocables >= 48 dp en alto y ancho (ref: "Touch Target Size", Android 48 dp), separadas >= 8 dp.
- Respetar insets del sistema (barras, gestos) en pantallas y hojas (ref: "Safe Area Insets").
- Modo oscuro: usar solo tokens; verificar contraste en ambos. Las zonas hero y el plano son oscuros a propósito en los dos modos.
- Animaciones 150-300 ms, solo las continuas en indicadores de carga/vivo; respetar "reducir animaciones" (ref: "Respect Reduced Motion").
- Actualizaciones asíncronas importantes (alerta nueva, estado del robot) se anuncian con `liveRegion` (ref: "Dynamic Updates").

## 6. Checklist pre-entrega (por pantalla)

- [ ] Hay una sola acción primaria visible por zona.
- [ ] La parada global y las alertas críticas siguen accesibles en esta pantalla.
- [ ] Cero `Color(0x…)`, `fontSize`, `.sp` o radios literales fuera del tema (ref: "Design system: hardcoded values").
- [ ] Espaciados y tamaños pertenecen a la escala 4/8 (4, 8, 12, 16, 20-24, 32).
- [ ] Tipografía solo vía `MaterialTheme.typography`; ningún texto de lectura < 12 sp.
- [ ] Probada en claro y oscuro, contraste >= 4.5:1 en texto (ref: "Color Contrast", "Light/Dark Contrast").
- [ ] Probada con fuente 1.3x y 1.5x: sin solapes, sin palabras cortadas, sin scroll horizontal.
- [ ] Tarjetas hermanas con igual alto; título > valor > caption bien marcados.
- [ ] Estado transmitido con color + ícono + texto, nunca solo color (ref: "Color Only").
- [ ] Zonas tocables >= 48 dp con >= 8 dp entre sí; íconos tocables con `contentDescription` (ref: "Icon Button Labels").
- [ ] Confirmaciones solo con `ConfirmationDialog`; acciones destructivas con verbo explícito.
- [ ] Carga dentro del botón, error con camino de recuperación, éxito confirmado, vacío con acción (ref: "Loading Buttons", "Error Recovery", "Empty States").
- [ ] Textos en sentence case, empiezan en mayúscula, voseo, captions <= 2 líneas, sin "simulado".
- [ ] Un único scroll vertical; lista larga con `LazyColumn` y `key` estable (ref compose: "Prefer LazyColumn", "Use key in Lazy").
- [ ] Composables sin lógica de negocio; estado hoisted (ref compose: "Pure UI composables", "Stateless by default").
