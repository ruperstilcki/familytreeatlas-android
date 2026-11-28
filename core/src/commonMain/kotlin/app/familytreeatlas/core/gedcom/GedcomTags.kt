package app.familytreeatlas.core.gedcom

import app.familytreeatlas.core.model.EventType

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
}
