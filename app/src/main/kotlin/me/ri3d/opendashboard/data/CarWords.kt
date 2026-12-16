package me.ri3d.opendashboard.data

/** German names for the values of the catalogue, for the launcher's own pages. The engine has the English ones. */
object CarWords {
    private val GERMAN: Map<String, String> = """
        speed=Geschwindigkeit
        rpm=Motordrehzahl
        running=Motor läuft
        gear=Gang
        fuel.level=Tankinhalt
        battery.level=Ladung der Fahrbatterie
        battery.voltage=Spannung der 12-V-Batterie
        range=Reichweite
        odometer=Kilometerstand
        consumption=Verbrauch in Litern je 100 km
        temperature.outside=Außentemperatur
        temperature.inside=Innentemperatur
        temperature.coolant=Kühlmitteltemperatur
        temperature.oil=Öltemperatur
        doors.open=Eine Tür ist offen
        doors.frontLeft=Tür vorne links ist offen
        doors.frontRight=Tür vorne rechts ist offen
        doors.rearLeft=Tür hinten links ist offen
        doors.rearRight=Tür hinten rechts ist offen
        trunk=Kofferraum ist offen
        hood=Motorhaube ist offen
        locked=Auto ist abgeschlossen
        parkingBrake=Feststellbremse ist angezogen
        lights.low=Abblendlicht ist an
        lights.high=Fernlicht ist an
        lights.left=Blinker links
        lights.right=Blinker rechts
        tyres.frontLeft=Reifendruck vorne links
        tyres.frontRight=Reifendruck vorne rechts
        tyres.rearLeft=Reifendruck hinten links
        tyres.rearRight=Reifendruck hinten rechts
        warnings=Warnungen
        climate.temperature.driver=Gewählte Temperatur, Fahrer
        climate.temperature.passenger=Gewählte Temperatur, Beifahrer
        climate.seat.driver=Sitzheizung, Fahrer
        climate.seat.passenger=Sitzheizung, Beifahrer
        climate.fan=Gebläse
        climate.cooling=Klimaanlage ist an
        climate.defrost.front=Frontscheibe wird freigemacht
        climate.defrost.rear=Heckscheibe wird beheizt
        climate.recirculation=Umluft ist an
        parking.front.left=Meter bis zum Hindernis vorne links
        parking.front.centre=Meter bis zum Hindernis vorne Mitte
        parking.front.right=Meter bis zum Hindernis vorne rechts
        parking.rear.left=Meter bis zum Hindernis hinten links
        parking.rear.centre=Meter bis zum Hindernis hinten Mitte
        parking.rear.right=Meter bis zum Hindernis hinten rechts
    """.trim().lines().associate { "vehicle." + it.trim().substringBefore('=') to it.substringAfter('=').trim() }

    fun german(key: String, otherwise: String): String = GERMAN[key] ?: otherwise
}
