/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.wallpaper

import androidx.annotation.DrawableRes
import io.element.android.libraries.matrix.api.telemat.WallpaperSetting
import io.element.android.libraries.matrix.ui.R
import java.time.LocalDateTime
import java.time.ZoneId

/** An ornament for the background of chats: one seamless tile, three pixels to a dp. */
data class Ornament(
    val id: String,
    val title: String,
    val about: String,
    @DrawableRes val light: Int,
    @DrawableRes val dark: Int,
    val lightGround: Long,
    val darkGround: Long,
)

data class OrnamentGroup(val title: String, val ornaments: List<Ornament>)

/** The same as in the web app: drawn by ornaments/make.py of telemat-server. */
val ORNAMENTS = listOf(
    OrnamentGroup(
        title = "Carpets",
        ornaments = listOf(
            Ornament("persian", "Persian garden", "Palmettes, vines and the curved leaf, boteh", R.drawable.ornament_persian_light, R.drawable.ornament_persian_dark, 0xFFF6EBE0, 0xFF241A1B),
            Ornament("bukhara", "Bukhara", "The octagons of a Turkmen carpet", R.drawable.ornament_bukhara_light, R.drawable.ornament_bukhara_dark, 0xFFF5E3DC, 0xFF2A1517),
            Ornament("kilim", "Kilim", "Anatolian medallions with ram's horns", R.drawable.ornament_kilim_light, R.drawable.ornament_kilim_dark, 0xFFF7ECDD, 0xFF231B19),
            Ornament("suzani", "Suzani", "Embroidered suns and pomegranates of Uzbekistan", R.drawable.ornament_suzani_light, R.drawable.ornament_suzani_dark, 0xFFF8EFE4, 0xFF231A1C),
            Ornament("shyrdak", "Shyrdak", "Ram's horns on Kyrgyz felt", R.drawable.ornament_shyrdak_light, R.drawable.ornament_shyrdak_dark, 0xFFF8EEE2, 0xFF211A1A),
            Ornament("beniourain", "Beni Ourain", "Diamonds of undyed wool from the Atlas mountains", R.drawable.ornament_beniourain_light, R.drawable.ornament_beniourain_dark, 0xFFF6F2EA, 0xFF1B1A19),
        ),
    ),
    OrnamentGroup(
        title = "Simple",
        ornaments = listOf(
            Ornament("cosy", "Cosy evening", "Tea, letters, yarn and the moon", R.drawable.ornament_cosy_light, R.drawable.ornament_cosy_dark, 0xFFF4F2EE, 0xFF17191C),
            Ornament("leaves", "Leaves", "Climbing stems", R.drawable.ornament_leaves_light, R.drawable.ornament_leaves_dark, 0xFFF1F4EF, 0xFF151A18),
            Ornament("dunes", "Dunes", "Lines the wind leaves in sand", R.drawable.ornament_dunes_light, R.drawable.ornament_dunes_dark, 0xFFF4F2F0, 0xFF17181B),
        ),
    ),
    OrnamentGroup(
        title = "Asia",
        ornaments = listOf(
            Ornament("seigaiha", "Seigaiha", "The waves of a calm sea, Japan", R.drawable.ornament_seigaiha_light, R.drawable.ornament_seigaiha_dark, 0xFFEDF3F4, 0xFF121B23),
            Ornament("asanoha", "Asanoha", "Hemp leaves of Japan, for children to grow as fast", R.drawable.ornament_asanoha_light, R.drawable.ornament_asanoha_dark, 0xFFEFF2F4, 0xFF13191F),
            Ornament("clouds", "Lucky clouds", "Clouds of good fortune, China", R.drawable.ornament_clouds_light, R.drawable.ornament_clouds_dark, 0xFFEEF3F4, 0xFF131B1F),
            Ornament("bojagi", "Bojagi", "A gift cloth pieced of silk, Korea", R.drawable.ornament_bojagi_light, R.drawable.ornament_bojagi_dark, 0xFFF8F5F1, 0xFF1A1A1D),
            Ornament("jali", "Jali", "A pierced stone screen of Mughal India", R.drawable.ornament_jali_light, R.drawable.ornament_jali_dark, 0xFFF6EEE6, 0xFF211C1A),
            Ornament("blockprint", "Block print", "Small flowers stamped by hand in Jaipur, India", R.drawable.ornament_blockprint_light, R.drawable.ornament_blockprint_dark, 0xFFFAF3EA, 0xFF1E1A1B),
            Ornament("kawung", "Kawung", "Palm fruit in the batik of Java", R.drawable.ornament_kawung_light, R.drawable.ornament_kawung_dark, 0xFFF6EEE2, 0xFF1F1A16),
            Ornament("iznik", "Iznik", "Tulips and carnations on Ottoman tiles", R.drawable.ornament_iznik_light, R.drawable.ornament_iznik_dark, 0xFFF2F5F7, 0xFF121A25),
            Ornament("borjgali", "Borjgali", "The turning sun of Georgia, and grapevine", R.drawable.ornament_borjgali_light, R.drawable.ornament_borjgali_dark, 0xFFF6EFE7, 0xFF1E191B),
        ),
    ),
    OrnamentGroup(
        title = "Europe",
        ornaments = listOf(
            Ornament("azulejo", "Azulejo", "Painted tiles of Portugal", R.drawable.ornament_azulejo_light, R.drawable.ornament_azulejo_dark, 0xFFF4F6F8, 0xFF131A26),
            Ornament("celtic", "Celtic knots", "Rings woven over and under, and triskeles", R.drawable.ornament_celtic_light, R.drawable.ornament_celtic_dark, 0xFFF1F4EC, 0xFF151C18),
            Ornament("meander", "Meander", "The key, waves and laurel of Greek pottery", R.drawable.ornament_meander_light, R.drawable.ornament_meander_dark, 0xFFF8F0E6, 0xFF1F1A18),
            Ornament("selburose", "Selburose", "The knitted rose of Selbu, Norway", R.drawable.ornament_selburose_light, R.drawable.ornament_selburose_dark, 0xFFF3F3F3, 0xFF191A1E),
        ),
    ),
    OrnamentGroup(
        title = "Africa",
        ornaments = listOf(
            Ornament("zellige", "Zellige", "Moroccan stars of cut tiles", R.drawable.ornament_zellige_light, R.drawable.ornament_zellige_dark, 0xFFF3F1E9, 0xFF15201F),
            Ornament("kente", "Kente", "Woven strips of Ghana", R.drawable.ornament_kente_light, R.drawable.ornament_kente_dark, 0xFFF8F0DC, 0xFF1F1C14),
            Ornament("bogolan", "Bogolan", "Signs painted with river mud, Mali", R.drawable.ornament_bogolan_light, R.drawable.ornament_bogolan_dark, 0xFFF5EDDF, 0xFF1D1915),
            Ornament("ndebele", "Ndebele", "Painted houses of South Africa", R.drawable.ornament_ndebele_light, R.drawable.ornament_ndebele_dark, 0xFFF7F3EA, 0xFF1A1A1E),
        ),
    ),
    OrnamentGroup(
        title = "The Americas and the Pacific",
        ornaments = listOf(
            Ornament("andes", "Andes", "The stepped cross of Andean weaving", R.drawable.ornament_andes_light, R.drawable.ornament_andes_dark, 0xFFF6EDE8, 0xFF211A20),
            Ornament("otomi", "Otomi", "Embroidered animals of Tenango, Mexico", R.drawable.ornament_otomi_light, R.drawable.ornament_otomi_dark, 0xFFFBF5EE, 0xFF1E191D),
            Ornament("siapo", "Siapo", "Bark cloth of Samoa, with breadfruit leaves", R.drawable.ornament_siapo_light, R.drawable.ornament_siapo_dark, 0xFFF6ECE0, 0xFF1F1916),
        ),
    ),
    OrnamentGroup(
        title = "Ukraine",
        ornaments = listOf(
            Ornament("petrykivka", "Petrykivka", "Flowers of brush strokes, from the village of Petrykivka", R.drawable.ornament_petrykivka_light, R.drawable.ornament_petrykivka_dark, 0xFFF8F2E6, 0xFF1C1D1B),
            Ornament("pryimachenko", "Pryimachenko", "A beast and a bird in the spirit of Maria Pryimachenko", R.drawable.ornament_pryimachenko_light, R.drawable.ornament_pryimachenko_dark, 0xFFF3F1E2, 0xFF16202A),
            Ornament("vyshyvanka", "Vyshyvanka", "The embroidered shirt, in cross-stitch", R.drawable.ornament_vyshyvanka_light, R.drawable.ornament_vyshyvanka_dark, 0xFFF9F5EE, 0xFF1D1B1E),
            Ornament("rushnyk", "Rushnyk", "The tree of life with two birds, on an embroidered cloth", R.drawable.ornament_rushnyk_light, R.drawable.ornament_rushnyk_dark, 0xFFFAF6F0, 0xFF1D1B1E),
        ),
    ),
    OrnamentGroup(
        title = "Nature",
        ornaments = listOf(
            Ornament("meadow", "Meadow", "Poppies, cornflowers, camomile and wheat", R.drawable.ornament_meadow_light, R.drawable.ornament_meadow_dark, 0xFFF3F4E4, 0xFF161D18),
            Ornament("forest", "Forest", "Spruces, ferns, mushrooms and acorns", R.drawable.ornament_forest_light, R.drawable.ornament_forest_dark, 0xFFEFF2E6, 0xFF141C18),
            Ornament("sea", "Sea", "Fish, shells and seaweed", R.drawable.ornament_sea_light, R.drawable.ornament_sea_dark, 0xFFE8F3F3, 0xFF101C22),
        ),
    ),
    OrnamentGroup(
        title = "Technology",
        ornaments = listOf(
            Ornament("circuit", "Circuit", "A circuit board laid out like a carpet", R.drawable.ornament_circuit_light, R.drawable.ornament_circuit_dark, 0xFFEDF3EE, 0xFF101C1A),
            Ornament("robots", "Robots", "A woven row of robots", R.drawable.ornament_robots_light, R.drawable.ornament_robots_dark, 0xFFF1F0EC, 0xFF17191D),
            Ornament("orbits", "Orbits", "Planets, rockets and stars", R.drawable.ornament_orbits_light, R.drawable.ornament_orbits_dark, 0xFFEFEEF7, 0xFF14142A),
        ),
    ),
    OrnamentGroup(
        title = "For fun",
        ornaments = listOf(
            Ornament("cats", "Cats", "They own the carpet", R.drawable.ornament_cats_light, R.drawable.ornament_cats_dark, 0xFFF7F0E6, 0xFF1D1A1C),
            Ornament("varenyky", "Varenyky", "Dumplings with character, and cherries", R.drawable.ornament_varenyky_light, R.drawable.ornament_varenyky_dark, 0xFFF2F0E4, 0xFF1B1C18),
        ),
    ),
    OrnamentGroup(
        title = "Holidays",
        ornaments = listOf(
            Ornament("korovai", "Korovai", "A birthday: the festive bread of Ukraine, and candles", R.drawable.ornament_korovai_light, R.drawable.ornament_korovai_dark, 0xFFF8F1E6, 0xFF1D191A),
            Ornament("malanka", "Malanka", "New Year: the masked goat goes from house to house", R.drawable.ornament_malanka_light, R.drawable.ornament_malanka_dark, 0xFFF4ECEA, 0xFF1C171D),
            Ornament("pavuk", "Christmas spider", "Christmas: the spider whose web turned to silver, and straw pavuky", R.drawable.ornament_pavuk_light, R.drawable.ornament_pavuk_dark, 0xFFEEF1F4, 0xFF141A24),
            Ornament("jianzhi", "Jianzhi", "Lunar New Year: flowers cut from paper for the windows", R.drawable.ornament_jianzhi_light, R.drawable.ornament_jianzhi_dark, 0xFFF9ECE6, 0xFF221516),
            Ornament("nowruz", "Nowruz", "The new year of spring: goldfish, sprouts and hyacinths", R.drawable.ornament_nowruz_light, R.drawable.ornament_nowruz_dark, 0xFFF2F5EC, 0xFF141D1A),
            Ornament("pysanka", "Pysanky", "Easter: eggs written with wax", R.drawable.ornament_pysanka_light, R.drawable.ornament_pysanka_dark, 0xFFF6F1E4, 0xFF1B1B1C),
            Ornament("kupala", "Ivana Kupala", "Midsummer: wreaths on the river, a fire and the fern flower", R.drawable.ornament_kupala_light, R.drawable.ornament_kupala_dark, 0xFFECF1EC, 0xFF0F1A20),
            Ornament("nyva", "Wheat and storks", "Ukraine's Independence Day", R.drawable.ornament_nyva_light, R.drawable.ornament_nyva_dark, 0xFFEDF3FA, 0xFF111B2C),
            Ornament("kolam", "Kolam", "Diwali: rice flour drawings and clay lamps", R.drawable.ornament_kolam_light, R.drawable.ornament_kolam_dark, 0xFFF6EFE9, 0xFF1E161F),
            Ornament("samhain", "Samhain", "Halloween as it began: lanterns carved of turnips", R.drawable.ornament_samhain_light, R.drawable.ornament_samhain_dark, 0xFFF3EEEA, 0xFF17151D),
            Ornament("papel", "Papel picado", "Día de Muertos: cut paper and marigolds", R.drawable.ornament_papel_light, R.drawable.ornament_papel_dark, 0xFFFAF0E8, 0xFF1F171E),
        ),
    ),
)

private val byId = ORNAMENTS.flatMap { it.ornaments }.associateBy { it.id }

/** Null for "none", and for those of a newer version. */
fun ornament(id: String?): Ornament? = byId[id]

/** The ornament for all chats at a time, as they change every hour; those of holidays wait for their days. */
fun WallpaperSetting.current(now: LocalDateTime): String? {
    val turns = ORNAMENTS.takeIf { hourly }
        ?.find { group -> group.title != "Holidays" && group.ornaments.any { it.id == id } }
        ?.ornaments
        ?: return id
    val hours = (now.hourSince1970() - since).coerceAtLeast(0)
    return turns[((turns.indexOfFirst { it.id == id } + hours) % turns.size).toInt()].id
}

fun LocalDateTime.hourSince1970(): Long = atZone(ZoneId.systemDefault()).toEpochSecond().floorDiv(3600)
