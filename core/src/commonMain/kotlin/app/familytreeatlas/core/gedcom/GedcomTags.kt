package app.familytreeatlas.core.gedcom

import app.familytreeatlas.core.model.AssociationRole
import app.familytreeatlas.core.model.EventType
import app.familytreeatlas.core.model.Sex
import app.familytreeatlas.core.text.foldText

/** How GEDCOM event and attribute tags map to [EventType], shared by import and export. */
internal object GedcomTags {
    /** Tags with their own event type. `CHR` and `BAPM` are both baptism; export uses `BAPM`. */
    val PERSON_EVENTS = mapOf(
        "BIRT" to EventType.BIRTH, "CHR" to EventType.BAPTISM, "BAPM" to EventType.BAPTISM,
        "DEAT" to EventType.DEATH, "BURI" to EventType.BURIAL, "OCCU" to EventType.OCCUPATION,
        "RESI" to EventType.RESIDENCE, "EVEN" to EventType.CUSTOM, "FACT" to EventType.CUSTOM,
    )
    val FAMILY_EVENTS = mapOf("MARR" to EventType.MARRIAGE, "DIV" to EventType.DIVORCE, "EVEN" to EventType.CUSTOM, "FACT" to EventType.CUSTOM)

    val EXPORT_TAG = mapOf(
        EventType.BIRTH to "BIRT", EventType.BAPTISM to "BAPM", EventType.DEATH to "DEAT", EventType.BURIAL to "BURI",
        EventType.OCCUPATION to "OCCU", EventType.RESIDENCE to "RESI", EventType.MARRIAGE to "MARR", EventType.DIVORCE to "DIV",
    )

    /** Other standard tags, imported as custom events named in English and exported with the same tag. */
    val OTHER_PERSON = mapOf(
        "ADOP" to "Adoption", "BARM" to "Bar mitzvah", "BASM" to "Bas mitzvah", "BLES" to "Blessing",
        "CHRA" to "Adult christening", "CONF" to "Confirmation", "FCOM" to "First communion", "ORDN" to "Ordination",
        "NATU" to "Naturalization", "EMIG" to "Emigration", "IMMI" to "Immigration", "CENS" to "Census",
        "PROB" to "Probate", "WILL" to "Will", "GRAD" to "Graduation", "RETI" to "Retirement", "CREM" to "Cremation",
        "CAST" to "Caste", "DSCR" to "Physical description", "EDUC" to "Education", "IDNO" to "ID number",
        "NATI" to "Nationality", "NCHI" to "Number of children", "NMR" to "Number of marriages", "PROP" to "Property",
        "RELI" to "Religion", "SSN" to "Social security number", "TITL" to "Title",
    )
    val OTHER_FAMILY = mapOf(
        "ANUL" to "Annulment", "CENS" to "Census", "DIVF" to "Divorce filed", "ENGA" to "Engagement",
        "MARB" to "Marriage banns", "MARC" to "Marriage contract", "MARL" to "Marriage license",
        "MARS" to "Marriage settlement", "RESI" to "Residence", "NCHI" to "Number of children",
    )

    /** Tags whose value is the fact itself (description), not "Y". */
    val VALUE_TAGS = setOf("OCCU", "FACT", "EVEN", "CAST", "DSCR", "EDUC", "IDNO", "NATI", "NCHI", "NMR", "PROP", "RELI", "SSN", "TITL")

    /**
     * What kind of kum an `ASSO` role names (`RELA` text, or GEDCOM 7 `ROLE` and its `PHRASE`),
     * in Latin or Cyrillic. A plain "kum" is a godparent under a person and a wedding witness
     * under a couple, so it fits [role] either way. Other roles (friend, neighbour…) are not kumovi.
     */
    fun namesKum(text: String?, role: AssociationRole): Boolean {
        val t = foldText(text ?: return false)
        val wedding = t == "witn" || "witness" in t || "venc" in t
        val baptism = t.startsWith("god") || "krst" in t
        val kum = t.startsWith("kum")
        return when (role) {
            AssociationRole.GODPARENT -> !wedding && (baptism || kum)
            AssociationRole.WEDDING_WITNESS -> !baptism && (wedding || kum)
        }
    }

    /** Text of an exported note with a date (`_FTA_DATE`): the date goes in front, for other programs. */
    fun datedNoteText(date: String, text: String): String = "$date: $text"

    /** `RELA` written for a kum whose original text is not known. */
    fun relaFor(role: AssociationRole, kumSex: Sex?): String = when (role) {
        AssociationRole.GODPARENT -> when (kumSex) {
            Sex.M -> "Godfather"
            Sex.F -> "Godmother"
            else -> "Godparent"
        }
        AssociationRole.WEDDING_WITNESS -> "Witness"
    }
}
