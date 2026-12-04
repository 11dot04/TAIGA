package app.taiga

class Cover(val id: String, val t: String, val s: String, val g: String, val gif: Boolean, val bg: Long)

/** Every group icon, newest first. Files live in assets/icons: <id>.jpg (or .gif) and <id>_s.jpg. */
val COVERS = listOf(
    Cover("8691faa0", "Then, Now, Forever", "White edition", "Editions", false, 0xFFC7E0DD),
    Cover("d6f2a6de", "Years On", "", "Editions", false, 0xFF000000),
    Cover("b56d332a", "Champions Edition", "", "Editions", false, 0xFF3A516B),
    Cover("4872ea8b", "Nostalgia Edition", "", "Editions", false, 0xFFFE81C2),
    Cover("1b03c906", "After Dark", "Moving", "Editions", true, 0xFF020405),
    Cover("a5ffa8a7", "After Dark", "Still", "Editions", false, 0xFF000000),
    Cover("73c1f322", "Long Distance Edition", "", "Editions", false, 0xFFED929A),
    Cover("43a21772", "Ludo Edition", "Bring back the colours", "Editions", false, 0xFFC1BDBE),
    Cover("acdc5de4", "Rebirth Edition", "", "Editions", false, 0xFFFC8201),
    Cover("262c16ef", "Nine Years Strong", "", "Editions", false, 0xFF423C37),
    Cover("bbcada73", "The Captains", "Aryan K. and Nikhil K.", "Rewind", false, 0xFFB88D47),
    Cover("63caca9e", "The Survivors", "Aryan R. and Aryan K.", "Rewind", false, 0xFF0E1A30),
    Cover("e876d792", "The Unstoppable & The Immovable", "Nikhil K. and Aryan R.", "Rewind", false, 0xFF396697),
    Cover("46bf0de1", "The Banter Duo", "Aryan K. and Ayush R.", "Rewind", false, 0xFF5D132A),
    Cover("2c3de6f8", "The Nerds", "Aryan R. and Ayush R.", "Rewind", false, 0xFF3A6DB3),
    Cover("0f3eb897", "The Strangers", "Ayush R. and Nikhil K.", "Rewind", false, 0xFFAB8930),
    Cover("cf552336", "The Butterfly", "", "Marks", false, 0xFFE16539),
    Cover("4e770d2f", "Bike Crew", "", "Marks", false, 0xFF814256),
    Cover("736739dc", "Orange, Numbered", "", "Marks", false, 0xFFE15739),
    Cover("9158839f", "Since 2017", "", "Marks", false, 0xFFFFFFFF),
)
