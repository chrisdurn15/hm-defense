package fr.mesabloo.heavymachdefense.data

import fr.mesabloo.heavymachdefense.data.SpecialKind
import kotlinx.serialization.Serializable

/**
 * A build set or special attack on a battle slot. Sealed, so the save's JSON knows every kind: as an abstract class
 * only the kinds registered for polymorphism could be written, and saving after winning a special attack crashed
 * ("Class 'SpecialSlot' is not registered for polymorphic serialization"). The JSON is the same as before
 * ("type" is the class name).
 */
@Serializable
sealed class Slot

@Serializable
data class MachineSlot(val kind: MachineKind) : Slot()

@Serializable
data class TurretSlot(val kind: TurretKind) : Slot()

@Serializable
data class SpecialSlot(val kind: SpecialKind) : Slot()