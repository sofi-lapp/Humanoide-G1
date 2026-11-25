package ar.habitat.data

import ar.habitat.model.*

object MockData {
    val prechecks: List<String> = listOf(
        "El titular autorizó el acceso y el registro de conteos (sin fotos, audio ni planos).",
        "Las personas presentes y las mascotas fueron avisadas y están fuera del recorrido.",
        "Las puertas interiores están abiertas y los accesos despejados.",
        "El punto seguro (P) está libre para el regreso.",
        "Hay una persona en el lugar lista para intervenir.",
    )

    val roomOptions: List<String> = listOf(
        "Living",
        "Cocina",
        "Dormitorio",
        "Baño",
        "Comedor",
        "Escritorio",
        "Lavadero",
        "Balcón",
        "Pasillo",
        "Vestidor",
    )

    val dialogText: Map<Command, String> = mapOf(
        Command.C01 to "El robot va a recorrer los ambientes en este orden y volver al punto seguro. Revisá los datos antes de iniciar.",
        Command.C02 to "",
        Command.C03 to "",
        Command.C04 to "El robot se detiene donde está y la inspección termina cancelada. Se conserva lo evaluado; los ambientes restantes quedan sin evaluar.",
        Command.C05 to "El robot deja de inspeccionar y vuelve al punto seguro (P). La inspección termina incompleta y conserva lo evaluado.",
        Command.C06 to "Detiene el movimiento y aborta la inspección. Usala ante un riesgo. Es un comando de software: no reemplaza una parada de emergencia física.",
        Command.C07 to "La comprobación presencial es simulada. Reconocer no resuelve la causa ni rehabilita el movimiento.",
    )

    fun createDemoState(nowMs: Long = System.currentTimeMillis()): DomainState {
        fun minutesAgo(minutes: Long): Long = nowMs - minutes * 60_000L
        fun completeRoom(ids: List<String> = emptyList()) = RoomResult(
            ids = ids,
            coverage = 1f,
            blocked = false,
            timeRatio = 1f,
            stabilizationRequests = 0,
        )

        val araoz = Property(
            id = "p-demo-1",
            name = "Depto. Aráoz",
            address = "Aráoz 2147, Palermo",
            rooms = listOf("Living", "Cocina", "Dormitorio", "Baño"),
            route = listOf("Living", "Cocina", "Dormitorio", "Baño"),
        )
        val olivos = Property(
            id = "p-demo-2",
            name = "Casa Olivos",
            address = "Juan B. Justo 1632, Olivos",
            rooms = listOf("Hall", "Living", "Cocina", "Dormitorio", "Patio"),
            route = listOf("Hall", "Living", "Cocina", "Dormitorio", "Patio"),
        )
        val dorrego = Property(
            id = "p-demo-3",
            name = "Loft Dorrego",
            address = "Dorrego 1745, Chacarita",
            rooms = listOf("Acceso", "Living", "Cocina", "Entrepiso"),
            route = listOf("Acceso", "Living", "Cocina", "Entrepiso"),
        )

        val missions = listOf(
            Mission(
                id = "m-1",
                property = araoz,
                scenario = Scenario.Normal,
                status = MissionStatus.Completed,
                index = araoz.rooms.size,
                startedAtMs = minutesAgo(180),
                endedAtMs = minutesAgo(171),
                rooms = linkedMapOf(
                    "Living" to completeRoom(listOf("silla-1")),
                    "Cocina" to completeRoom(listOf("caja-1", "banqueta-1")),
                    "Dormitorio" to completeRoom(),
                    "Baño" to completeRoom(listOf("cesto-1")),
                ),
            ),
            Mission(
                id = "m-2",
                property = olivos,
                scenario = Scenario.ExcessObstacles,
                status = MissionStatus.Completed,
                index = olivos.rooms.size,
                startedAtMs = minutesAgo(1_590),
                endedAtMs = minutesAgo(1_579),
                rooms = linkedMapOf(
                    "Hall" to completeRoom(listOf("paragüero-1")),
                    "Living" to completeRoom(listOf("mesa-1", "sillón-1")),
                    "Cocina" to completeRoom(
                        listOf("caja-2", "silla-2", "carrito-1", "bolsa-1", "balde-1", "cesto-2"),
                    ),
                    "Dormitorio" to completeRoom(listOf("valija-1")),
                    "Patio" to completeRoom(),
                ),
            ),
            Mission(
                id = "m-3",
                property = dorrego,
                scenario = Scenario.Disconnect,
                status = MissionStatus.Aborted,
                index = 1,
                startedAtMs = minutesAgo(3_020),
                endedAtMs = minutesAgo(3_016),
                rooms = linkedMapOf(
                    "Acceso" to completeRoom(listOf("maceta-1")),
                    "Living" to RoomResult(ids = listOf("mesa-baja-1"), coverage = 0.5f),
                    "Cocina" to RoomResult(coverage = 0f),
                    "Entrepiso" to RoomResult(coverage = 0f),
                ),
            ),
        )

        val orders = listOf(
            DomainOrder(
                id = "o-1",
                command = Command.C01,
                status = OrderStatus.Confirmed,
                createdAtMs = minutesAgo(180),
                updatedAtMs = minutesAgo(179),
                effect = "inspección iniciada",
                missionId = "m-1",
            ),
            DomainOrder(
                id = "o-2",
                command = Command.C01,
                status = OrderStatus.Confirmed,
                createdAtMs = minutesAgo(1_590),
                updatedAtMs = minutesAgo(1_589),
                effect = "inspección iniciada",
                missionId = "m-2",
            ),
            DomainOrder(
                id = "o-3",
                command = Command.C01,
                status = OrderStatus.NoResponse,
                createdAtMs = minutesAgo(3_020),
                updatedAtMs = minutesAgo(3_016),
                reason = "Enlace interrumpido durante la inspección",
                effect = "sin ejecución restaurada",
                missionId = "m-3",
            ),
        )

        val alerts = listOf(
            AlertItem(
                id = "a-1",
                text = "Obstáculo alto detectado en cocina",
                severity = AlertSeverity.Warning,
                acknowledged = true,
                acknowledgedAtMs = minutesAgo(160),
                active = false,
                occurredAtMs = minutesAgo(165),
                missionId = "m-1",
                kind = AlertKind.OBSTACLES,
            ),
            AlertItem(
                id = "a-2",
                text = "Exceso de obstáculos en cocina",
                severity = AlertSeverity.Warning,
                acknowledged = true,
                acknowledgedAtMs = minutesAgo(1_575),
                active = false,
                occurredAtMs = minutesAgo(1_581),
                missionId = "m-2",
                kind = AlertKind.OBSTACLES,
            ),
            AlertItem(
                id = "a-3",
                text = "Pérdida de enlace durante inspección",
                severity = AlertSeverity.Critical,
                acknowledged = true,
                acknowledgedAtMs = minutesAgo(3_010),
                active = false,
                occurredAtMs = minutesAgo(3_017),
                missionId = "m-3",
                kind = AlertKind.LINK_LOST,
            ),
        )

        val events = listOf(
            InspectionEvent("e-1", minutesAgo(180), "Inspección iniciada en Depto. Aráoz", "m-1"),
            InspectionEvent("e-2", minutesAgo(171), "Inspección completada y regreso al punto seguro", "m-1"),
            InspectionEvent("e-3", minutesAgo(1_581), "Umbral de obstáculos superado", "m-2"),
            InspectionEvent("e-4", minutesAgo(3_016), "Inspección abortada por pérdida de enlace", "m-3"),
        )

        return DomainState(
            properties = listOf(araoz, olivos, dorrego),
            missions = missions,
            orders = orders,
            alerts = alerts,
            events = events,
            robot = RobotState.Ready,
            battery = 92,
            link = true,
            lastUpdateMs = nowMs,
            movement = false,
            location = "P",
            checks = false,
            reconciled = true,
            returnPossible = true,
            scenario = Scenario.Normal,
            scenarioFired = false,
            rejectNext = false,
            warning = "",
            sequence = 4,
            nextStepMs = nowMs + 1000L,
        )
    }
}
