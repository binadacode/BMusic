package it.vfsfitvnm.vimusic.blend

import android.content.SharedPreferences
import androidx.core.content.edit
import it.vfsfitvnm.vimusic.car.contract.AnimatedDanceFloorRenderer
import it.vfsfitvnm.vimusic.car.contract.AutoAvatarConfig
import it.vfsfitvnm.vimusic.utils.blendHostAvatarKey
import org.json.JSONObject

data class AvatarChoiceOption(val id: String, val label: String)
data class AvatarColorOption(val id: String, val label: String, val hex: Long, val shadowHex: Long)

object BlendHostAvatarCatalog {
    val headShapes = listOf(
        AvatarChoiceOption("round", "Round"),
        AvatarChoiceOption("oval", "Oval"),
        AvatarChoiceOption("square", "Square"),
        AvatarChoiceOption("chubby", "Chubby")
    )

    val skinTones = listOf(
        AvatarColorOption("porcelain", "Fair", 0xFFFCE0CE, 0xFFE3B89E),
        AvatarColorOption("peach", "Peach", 0xFFF9C7A8, 0xFFD99E7B),
        AvatarColorOption("warm", "Warm", 0xFFE8A87C, 0xFFC48155),
        AvatarColorOption("caramel", "Tan", 0xFFC68258, 0xFF9B5D38),
        AvatarColorOption("chestnut", "Brown", 0xFF93573A, 0xFF6B3B24),
        AvatarColorOption("espresso", "Deep", 0xFF633724, 0xFF422214)
    )

    val earStyles = listOf(
        AvatarChoiceOption("none", "None"),
        AvatarChoiceOption("hoops", "Gold Hoops"),
        AvatarChoiceOption("studs", "Studs")
    )

    val hairStyles = listOf(
        AvatarChoiceOption("wavy", "Wavy"),
        AvatarChoiceOption("long", "Long"),
        AvatarChoiceOption("bun", "Top Bun"),
        AvatarChoiceOption("curly", "Curly"),
        AvatarChoiceOption("spiky", "Spiky"),
        AvatarChoiceOption("beanie", "Beanie"),
        AvatarChoiceOption("cap", "Cap"),
        AvatarChoiceOption("bald", "Bald")
    )

    val hairColors = listOf(
        AvatarColorOption("ink", "Ink", 0xFF2B211E, 0xFF17110F),
        AvatarColorOption("auburn", "Auburn", 0xFF8A4424, 0xFF5E2B14),
        AvatarColorOption("terracotta", "Rust", 0xFFC84B31, 0xFF932E19),
        AvatarColorOption("gold", "Gold", 0xFFD9A441, 0xFFA87922),
        AvatarColorOption("cream", "Platinum", 0xFFE8DED3, 0xFFBFB2A3),
        AvatarColorOption("cobalt", "Cobalt", 0xFF0051D5, 0xFF003694)
    )

    val eyeStyles = listOf(
        AvatarChoiceOption("classic", "Classic"),
        AvatarChoiceOption("happy", "Happy"),
        AvatarChoiceOption("wink", "Wink"),
        AvatarChoiceOption("glasses", "Glasses"),
        AvatarChoiceOption("shades", "Shades")
    )

    val mouthStyles = listOf(
        AvatarChoiceOption("smile", "Smile"),
        AvatarChoiceOption("grin", "Grin"),
        AvatarChoiceOption("smirk", "Smirk"),
        AvatarChoiceOption("oface", "Whoa"),
        AvatarChoiceOption("beard", "Beard")
    )

    val topStyles = listOf(
        AvatarChoiceOption("tee", "Crew Tee"),
        AvatarChoiceOption("hoodie", "Hoodie"),
        AvatarChoiceOption("jacket", "Jacket"),
        AvatarChoiceOption("striped", "Striped")
    )

    val topColors = listOf(
        AvatarColorOption("terracotta", "Clay Red", 0xFFC84B31, 0xFF8F2D18),
        AvatarColorOption("cobalt", "Cobalt", 0xFF0051D5, 0xFF003794),
        AvatarColorOption("teal", "Teal", 0xFF00647D, 0xFF004354),
        AvatarColorOption("ochre", "Ochre", 0xFFE0A100, 0xFFA67500),
        AvatarColorOption("charcoal", "Charcoal", 0xFF31302D, 0xFF1C1C19),
        AvatarColorOption("oat", "Oat", 0xFFE8DED3, 0xFFC2B6A8)
    )

    val sleeveStyles = listOf(
        AvatarChoiceOption("short", "Short"),
        AvatarChoiceOption("rolled", "3/4 Rolled"),
        AvatarChoiceOption("long", "Long")
    )

    val armPoses = listOf(
        AvatarChoiceOption("relaxed", "Relaxed"),
        AvatarChoiceOption("wave", "Wave"),
        AvatarChoiceOption("hype", "Hands Up"),
        AvatarChoiceOption("hips", "On Hips")
    )

    val pantsStyles = listOf(
        AvatarChoiceOption("joggers", "Joggers"),
        AvatarChoiceOption("shorts", "Shorts"),
        AvatarChoiceOption("cargo", "Cargo"),
        AvatarChoiceOption("slim", "Slim")
    )

    val pantsColors = listOf(
        AvatarColorOption("charcoal", "Charcoal", 0xFF31302D, 0xFF1C1C19),
        AvatarColorOption("denim", "Denim", 0xFF3D5A80, 0xFF263B57),
        AvatarColorOption("taupe", "Taupe", 0xFF8C716B, 0xFF634E49),
        AvatarColorOption("olive", "Olive", 0xFF5D6650, 0xFF3E4535),
        AvatarColorOption("clay", "Rust", 0xFFA6331B, 0xFF752110)
    )

    val shoeStyles = listOf(
        AvatarChoiceOption("sneakers", "Sneakers"),
        AvatarChoiceOption("hightops", "High-Tops"),
        AvatarChoiceOption("boots", "Boots"),
        AvatarChoiceOption("slides", "Slides")
    )

    val shoeColors = listOf(
        AvatarColorOption("white", "Cream", 0xFFF6F3EE, 0xFFC9C3B9),
        AvatarColorOption("black", "Ink", 0xFF262522, 0xFF141311),
        AvatarColorOption("red", "Red", 0xFFC84B31, 0xFF8F2D18),
        AvatarColorOption("cobalt", "Cobalt", 0xFF0051D5, 0xFF003794),
        AvatarColorOption("gold", "Gold", 0xFFE0A100, 0xFFA67500)
    )

    val danceStyles = listOf(
        AvatarChoiceOption("groove", "Two-Step"),
        AvatarChoiceOption("disco", "Disco"),
        AvatarChoiceOption("shuffle", "Shuffle"),
        AvatarChoiceOption("robot", "Robot"),
        AvatarChoiceOption("hype", "Party Jump"),
        AvatarChoiceOption("headbang", "Headbang")
    )

    fun danceLabel(id: String): String =
        danceStyles.firstOrNull { it.id == id }?.label ?: "Two-Step"
}

object BlendHostAvatarStore {
    private val validHeadShapes = BlendHostAvatarCatalog.headShapes.mapTo(HashSet()) { it.id }
    private val validSkins = BlendHostAvatarCatalog.skinTones.mapTo(HashSet()) { it.id }
    private val validEars = BlendHostAvatarCatalog.earStyles.mapTo(HashSet()) { it.id }
    private val validHairStyles = BlendHostAvatarCatalog.hairStyles.mapTo(HashSet()) { it.id }
    private val validHairColors = BlendHostAvatarCatalog.hairColors.mapTo(HashSet()) { it.id }
    private val validEyes = BlendHostAvatarCatalog.eyeStyles.mapTo(HashSet()) { it.id }
    private val validMouths = BlendHostAvatarCatalog.mouthStyles.mapTo(HashSet()) { it.id }
    private val validTopStyles = BlendHostAvatarCatalog.topStyles.mapTo(HashSet()) { it.id }
    private val validTopColors = BlendHostAvatarCatalog.topColors.mapTo(HashSet()) { it.id }
    private val validSleeves = BlendHostAvatarCatalog.sleeveStyles.mapTo(HashSet()) { it.id }
    private val validArmPoses = BlendHostAvatarCatalog.armPoses.mapTo(HashSet()) { it.id }
    private val validPantsStyles = BlendHostAvatarCatalog.pantsStyles.mapTo(HashSet()) { it.id }
    private val validPantsColors = BlendHostAvatarCatalog.pantsColors.mapTo(HashSet()) { it.id }
    private val validShoeStyles = BlendHostAvatarCatalog.shoeStyles.mapTo(HashSet()) { it.id }
    private val validShoeColors = BlendHostAvatarCatalog.shoeColors.mapTo(HashSet()) { it.id }
    private val validDanceStyles = BlendHostAvatarCatalog.danceStyles.mapTo(HashSet()) { it.id }
    private val validVibes = setOf("gentle", "cheer", "skip")
    private val validPedestals = setOf("oat", "terracotta", "cobalt", "obsidian")
    private val validProps = setOf("none", "headphones", "shades", "star", "mic")

    private val jsonPairRegex = Regex(""""([a-zA-Z0-9_]+)"\s*:\s*"([a-zA-Z0-9_-]+)"""")

    fun serialize(avatar: AutoAvatarConfig): String {
        val entries = listOf(
            "headShape" to avatar.headShape,
            "skin" to avatar.skin,
            "ears" to avatar.ears,
            "hairStyle" to avatar.hairStyle,
            "hairColor" to avatar.hairColor,
            "eyes" to avatar.eyes,
            "mouth" to avatar.mouth,
            "topStyle" to avatar.topStyle,
            "topColor" to avatar.topColor,
            "sleeve" to avatar.sleeve,
            "armPose" to avatar.armPose,
            "pantsStyle" to avatar.pantsStyle,
            "pantsColor" to avatar.pantsColor,
            "shoeStyle" to avatar.shoeStyle,
            "shoeColor" to avatar.shoeColor,
            "danceStyle" to avatar.danceStyle,
            "vibe" to avatar.vibe,
            "pedestal" to avatar.pedestal,
            "prop" to avatar.prop
        )
        return entries.joinToString(
            prefix = "{",
            postfix = "}",
            separator = ","
        ) { (k, v) -> "\"$k\":\"${v.replace("\"", "")}\"" }
    }

    fun deserialize(raw: String?): AutoAvatarConfig? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "{}") return null
        val map = HashMap<String, String>()
        for (match in jsonPairRegex.findAll(trimmed)) {
            map[match.groupValues[1]] = match.groupValues[2]
        }
        if (map.isEmpty()) return null

        val defaults = AutoAvatarConfig()
        fun pick(key: String, allowed: Set<String>, fallback: String): String {
            val v = map[key]
            return if (v != null && v in allowed) v else fallback
        }

        return AutoAvatarConfig(
            headShape = pick("headShape", validHeadShapes, defaults.headShape),
            skin = pick("skin", validSkins, defaults.skin),
            ears = pick("ears", validEars, defaults.ears),
            hairStyle = pick("hairStyle", validHairStyles, defaults.hairStyle),
            hairColor = pick("hairColor", validHairColors, defaults.hairColor),
            eyes = pick("eyes", validEyes, defaults.eyes),
            mouth = pick("mouth", validMouths, defaults.mouth),
            topStyle = pick("topStyle", validTopStyles, defaults.topStyle),
            topColor = pick("topColor", validTopColors, defaults.topColor),
            sleeve = pick("sleeve", validSleeves, defaults.sleeve),
            armPose = pick("armPose", validArmPoses, defaults.armPose),
            pantsStyle = pick("pantsStyle", validPantsStyles, defaults.pantsStyle),
            pantsColor = pick("pantsColor", validPantsColors, defaults.pantsColor),
            shoeStyle = pick("shoeStyle", validShoeStyles, defaults.shoeStyle),
            shoeColor = pick("shoeColor", validShoeColors, defaults.shoeColor),
            danceStyle = pick("danceStyle", validDanceStyles, defaults.danceStyle),
            vibe = pick("vibe", validVibes, defaults.vibe),
            pedestal = pick("pedestal", validPedestals, defaults.pedestal),
            prop = pick("prop", validProps, defaults.prop)
        )
    }

    fun loadCustomHostAvatar(prefs: SharedPreferences): AutoAvatarConfig? =
        deserialize(prefs.getString(blendHostAvatarKey, null))

    fun loadEffectiveHostAvatar(prefs: SharedPreferences, hostName: String): AutoAvatarConfig =
        loadCustomHostAvatar(prefs) ?: AnimatedDanceFloorRenderer.createDeterministicAvatar(hostName, 0)

    fun saveHostAvatar(prefs: SharedPreferences, avatar: AutoAvatarConfig) {
        prefs.edit { putString(blendHostAvatarKey, serialize(avatar)) }
    }

    fun clearHostAvatar(prefs: SharedPreferences) {
        prefs.edit { remove(blendHostAvatarKey) }
    }

    fun toBlendAvatarDto(avatar: AutoAvatarConfig): BlendAvatarDto = BlendAvatarDto(
        headShape = avatar.headShape,
        skin = avatar.skin,
        ears = avatar.ears,
        hairStyle = avatar.hairStyle,
        hairColor = avatar.hairColor,
        eyes = avatar.eyes,
        mouth = avatar.mouth,
        topStyle = avatar.topStyle,
        topColor = avatar.topColor,
        sleeve = avatar.sleeve,
        armPose = avatar.armPose,
        pantsStyle = avatar.pantsStyle,
        pantsColor = avatar.pantsColor,
        shoeStyle = avatar.shoeStyle,
        shoeColor = avatar.shoeColor,
        danceStyle = avatar.danceStyle,
        vibe = avatar.vibe,
        pedestal = avatar.pedestal,
        prop = avatar.prop
    )

    fun toJsonObject(avatar: BlendAvatarDto): JSONObject = JSONObject().apply {
        put("headShape", avatar.headShape)
        put("skin", avatar.skin)
        put("ears", avatar.ears)
        put("hairStyle", avatar.hairStyle)
        put("hairColor", avatar.hairColor)
        put("eyes", avatar.eyes)
        put("mouth", avatar.mouth)
        put("topStyle", avatar.topStyle)
        put("topColor", avatar.topColor)
        put("sleeve", avatar.sleeve)
        put("armPose", avatar.armPose)
        put("pantsStyle", avatar.pantsStyle)
        put("pantsColor", avatar.pantsColor)
        put("shoeStyle", avatar.shoeStyle)
        put("shoeColor", avatar.shoeColor)
        put("danceStyle", avatar.danceStyle)
        put("vibe", avatar.vibe)
        put("pedestal", avatar.pedestal)
        put("prop", avatar.prop)
    }
}
