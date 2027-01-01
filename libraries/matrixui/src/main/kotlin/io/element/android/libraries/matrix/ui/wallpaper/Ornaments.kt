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

/**
 * An ornament for the background of chats: one seamless tile, three pixels to a dp.
 *
 * @property light the tile for light themes, if it came with the app, and [dark] the one for dark themes.
 * @property version changes with the drawing.
 */
data class Ornament(
    val id: String,
    val title: String,
    val about: String,
    @DrawableRes val light: Int?,
    @DrawableRes val dark: Int?,
    val lightGround: Long,
    val darkGround: Long,
    val version: String,
)

data class OrnamentGroup(val title: String, val ornaments: List<Ornament>)

/** Those that came with the app, drawn by ornaments/make.py of telemat-server; [Ornaments] has the newest. */
internal val BUILT_IN_ORNAMENTS = listOf(
    OrnamentGroup(
        title = "Carpets",
        ornaments = listOf(
            Ornament("persian", "Persian garden", "Palmettes, vines and the curved leaf, boteh", R.drawable.ornament_persian_light, R.drawable.ornament_persian_dark, 0xFFF6EBE0, 0xFF241A1B, "6dbffa14"),
            Ornament("bukhara", "Bukhara", "The octagons of a Turkmen carpet", R.drawable.ornament_bukhara_light, R.drawable.ornament_bukhara_dark, 0xFFF5E3DC, 0xFF2A1517, "07eb8648"),
            Ornament("kilim", "Kilim", "Anatolian medallions with ram's horns", R.drawable.ornament_kilim_light, R.drawable.ornament_kilim_dark, 0xFFF7ECDD, 0xFF231B19, "78424114"),
            Ornament("suzani", "Suzani", "Embroidered suns and pomegranates of Uzbekistan", R.drawable.ornament_suzani_light, R.drawable.ornament_suzani_dark, 0xFFF8EFE4, 0xFF231A1C, "e220d4c9"),
            Ornament("shyrdak", "Shyrdak", "Ram's horns on Kyrgyz felt", R.drawable.ornament_shyrdak_light, R.drawable.ornament_shyrdak_dark, 0xFFF8EEE2, 0xFF211A1A, "430c5586"),
            Ornament("beniourain", "Beni Ourain", "Diamonds of undyed wool from the Atlas mountains", R.drawable.ornament_beniourain_light, R.drawable.ornament_beniourain_dark, 0xFFF6F2EA, 0xFF1B1A19, "3ea7b299"),
        ),
    ),
    OrnamentGroup(
        title = "Simple",
        ornaments = listOf(
            Ornament("cosy", "Cosy evening", "Tea, letters, yarn and the moon", R.drawable.ornament_cosy_light, R.drawable.ornament_cosy_dark, 0xFFF4F2EE, 0xFF17191C, "386246fe"),
            Ornament("leaves", "Leaves", "Climbing stems", R.drawable.ornament_leaves_light, R.drawable.ornament_leaves_dark, 0xFFF1F4EF, 0xFF151A18, "7fcb869c"),
            Ornament("dunes", "Dunes", "Lines the wind leaves in sand", R.drawable.ornament_dunes_light, R.drawable.ornament_dunes_dark, 0xFFF4F2F0, 0xFF17181B, "883c1b8c"),
        ),
    ),
    OrnamentGroup(
        title = "Asia",
        ornaments = listOf(
            Ornament("seigaiha", "Seigaiha", "The waves of a calm sea, Japan", R.drawable.ornament_seigaiha_light, R.drawable.ornament_seigaiha_dark, 0xFFEDF3F4, 0xFF121B23, "065678e0"),
            Ornament("asanoha", "Asanoha", "Hemp leaves of Japan, for children to grow as fast", R.drawable.ornament_asanoha_light, R.drawable.ornament_asanoha_dark, 0xFFEFF2F4, 0xFF13191F, "f845efcf"),
            Ornament("clouds", "Lucky clouds", "Clouds of good fortune, China", R.drawable.ornament_clouds_light, R.drawable.ornament_clouds_dark, 0xFFEEF3F4, 0xFF131B1F, "411701d8"),
            Ornament("bojagi", "Bojagi", "A gift cloth pieced of silk, Korea", R.drawable.ornament_bojagi_light, R.drawable.ornament_bojagi_dark, 0xFFF8F5F1, 0xFF1A1A1D, "9cc5c51d"),
            Ornament("jali", "Jali", "A pierced stone screen of Mughal India", R.drawable.ornament_jali_light, R.drawable.ornament_jali_dark, 0xFFF6EEE6, 0xFF211C1A, "a50d4843"),
            Ornament("blockprint", "Block print", "Small flowers stamped by hand in Jaipur, India", R.drawable.ornament_blockprint_light, R.drawable.ornament_blockprint_dark, 0xFFFAF3EA, 0xFF1E1A1B, "f07ff419"),
            Ornament("dongson", "Đông Sơn", "The sun and the herons of Vietnam's bronze drums", R.drawable.ornament_dongson_light, R.drawable.ornament_dongson_dark, 0xFFF4F1E6, 0xFF1A1A15, "3e6dcf66"),
            Ornament("ikat", "Ikat", "The cloth of clouds, Uzbekistan", R.drawable.ornament_ikat_light, R.drawable.ornament_ikat_dark, 0xFFF8EFE8, 0xFF1F181C, "09248a97"),
            Ornament("kawung", "Kawung", "Palm fruit in the batik of Java", R.drawable.ornament_kawung_light, R.drawable.ornament_kawung_dark, 0xFFF6EEE2, 0xFF1F1A16, "cafe1315"),
            Ornament("iznik", "Iznik", "Tulips and carnations on Ottoman tiles", R.drawable.ornament_iznik_light, R.drawable.ornament_iznik_dark, 0xFFF2F5F7, 0xFF121A25, "110d23c9"),
            Ornament("borjgali", "Borjgali", "The turning sun of Georgia, and grapevine", R.drawable.ornament_borjgali_light, R.drawable.ornament_borjgali_dark, 0xFFF6EFE7, 0xFF1E191B, "e5965ab0"),
        ),
    ),
    OrnamentGroup(
        title = "Europe",
        ornaments = listOf(
            Ornament("azulejo", "Azulejo", "Painted tiles of Portugal", R.drawable.ornament_azulejo_light, R.drawable.ornament_azulejo_dark, 0xFFF4F6F8, 0xFF131A26, "8e2bfa3c"),
            Ornament("celtic", "Celtic knots", "Rings woven over and under, and triskeles", R.drawable.ornament_celtic_light, R.drawable.ornament_celtic_dark, 0xFFF1F4EC, 0xFF151C18, "7dc97320"),
            Ornament("meander", "Meander", "The key, waves and laurel of Greek pottery", R.drawable.ornament_meander_light, R.drawable.ornament_meander_dark, 0xFFF8F0E6, 0xFF1F1A18, "aba137c2"),
            Ornament("selburose", "Selburose", "The knitted rose of Selbu, Norway", R.drawable.ornament_selburose_light, R.drawable.ornament_selburose_dark, 0xFFF3F3F3, 0xFF191A1E, "a08540a1"),
        ),
    ),
    OrnamentGroup(
        title = "Africa",
        ornaments = listOf(
            Ornament("zellige", "Zellige", "Moroccan stars of cut tiles", R.drawable.ornament_zellige_light, R.drawable.ornament_zellige_dark, 0xFFF3F1E9, 0xFF15201F, "de8d0be5"),
            Ornament("kente", "Kente", "Woven strips of Ghana", R.drawable.ornament_kente_light, R.drawable.ornament_kente_dark, 0xFFF8F0DC, 0xFF1F1C14, "a3505367"),
            Ornament("bogolan", "Bogolan", "Signs painted with river mud, Mali", R.drawable.ornament_bogolan_light, R.drawable.ornament_bogolan_dark, 0xFFF5EDDF, 0xFF1D1915, "33db1ca5"),
            Ornament("ndebele", "Ndebele", "Painted houses of South Africa", R.drawable.ornament_ndebele_light, R.drawable.ornament_ndebele_dark, 0xFFF7F3EA, 0xFF1A1A1E, "20fb9614"),
        ),
    ),
    OrnamentGroup(
        title = "The Americas and the Pacific",
        ornaments = listOf(
            Ornament("andes", "Andes", "The stepped cross of Andean weaving", R.drawable.ornament_andes_light, R.drawable.ornament_andes_dark, 0xFFF6EDE8, 0xFF211A20, "e21406a0"),
            Ornament("otomi", "Otomi", "Embroidered animals of Tenango, Mexico", R.drawable.ornament_otomi_light, R.drawable.ornament_otomi_dark, 0xFFFBF5EE, 0xFF1E191D, "d90c1029"),
            Ornament("siapo", "Siapo", "Bark cloth of Samoa, with breadfruit leaves", R.drawable.ornament_siapo_light, R.drawable.ornament_siapo_dark, 0xFFF6ECE0, 0xFF1F1916, "12bf72e4"),
        ),
    ),
    OrnamentGroup(
        title = "Ukraine",
        ornaments = listOf(
            Ornament("petrykivka", "Petrykivka", "Flowers of brush strokes, from the village of Petrykivka", R.drawable.ornament_petrykivka_light, R.drawable.ornament_petrykivka_dark, 0xFFF8F2E6, 0xFF1C1D1B, "3687f3e1"),
            Ornament("pryimachenko", "Pryimachenko", "A beast and a bird in the spirit of Maria Pryimachenko", R.drawable.ornament_pryimachenko_light, R.drawable.ornament_pryimachenko_dark, 0xFFF3F1E2, 0xFF16202A, "d58fe125"),
            Ornament("vyshyvanka", "Vyshyvanka", "The embroidered shirt, in cross-stitch", R.drawable.ornament_vyshyvanka_light, R.drawable.ornament_vyshyvanka_dark, 0xFFF9F5EE, 0xFF1D1B1E, "cd2fdc7c"),
            Ornament("rushnyk", "Rushnyk", "The tree of life with two birds, on an embroidered cloth", R.drawable.ornament_rushnyk_light, R.drawable.ornament_rushnyk_dark, 0xFFFAF6F0, 0xFF1D1B1E, "34b38943"),
        ),
    ),
    OrnamentGroup(
        title = "Nature",
        ornaments = listOf(
            Ornament("meadow", "Meadow", "Poppies, cornflowers, camomile and wheat", R.drawable.ornament_meadow_light, R.drawable.ornament_meadow_dark, 0xFFF3F4E4, 0xFF161D18, "219d98a1"),
            Ornament("forest", "Forest", "Spruces, ferns, mushrooms and acorns", R.drawable.ornament_forest_light, R.drawable.ornament_forest_dark, 0xFFEFF2E6, 0xFF141C18, "797c1898"),
            Ornament("sea", "Sea", "Fish, shells and seaweed", R.drawable.ornament_sea_light, R.drawable.ornament_sea_dark, 0xFFE8F3F3, 0xFF101C22, "f22a1547"),
        ),
    ),
    OrnamentGroup(
        title = "Technology",
        ornaments = listOf(
            Ornament("circuit", "Circuit", "A circuit board laid out like a carpet", R.drawable.ornament_circuit_light, R.drawable.ornament_circuit_dark, 0xFFEDF3EE, 0xFF101C1A, "eb084ab5"),
            Ornament("robots", "Robots", "A woven row of robots", R.drawable.ornament_robots_light, R.drawable.ornament_robots_dark, 0xFFF1F0EC, 0xFF17191D, "6acd6911"),
            Ornament("orbits", "Orbits", "Planets, rockets and stars", R.drawable.ornament_orbits_light, R.drawable.ornament_orbits_dark, 0xFFEFEEF7, 0xFF14142A, "71a9eeeb"),
        ),
    ),
    OrnamentGroup(
        title = "For fun",
        ornaments = listOf(
            Ornament("cats", "Cats", "They own the carpet", R.drawable.ornament_cats_light, R.drawable.ornament_cats_dark, 0xFFF7F0E6, 0xFF1D1A1C, "e7cd29b6"),
            Ornament("varenyky", "Varenyky", "Dumplings with character, and cherries", R.drawable.ornament_varenyky_light, R.drawable.ornament_varenyky_dark, 0xFFF2F0E4, 0xFF1B1C18, "1f760012"),
        ),
    ),
    OrnamentGroup(
        title = "Holidays",
        ornaments = listOf(
            Ornament("korovai", "Korovai", "A birthday: the festive bread of Ukraine, and candles", R.drawable.ornament_korovai_light, R.drawable.ornament_korovai_dark, 0xFFF8F1E6, 0xFF1D191A, "bdf0df18"),
            Ornament("malanka", "Malanka", "New Year: the masked goat goes from house to house", R.drawable.ornament_malanka_light, R.drawable.ornament_malanka_dark, 0xFFF4ECEA, 0xFF1C171D, "624abf24"),
            Ornament("pavuk", "Christmas spider", "Christmas: the spider whose web turned to silver, and straw pavuky", R.drawable.ornament_pavuk_light, R.drawable.ornament_pavuk_dark, 0xFFEEF1F4, 0xFF141A24, "62d6cbbd"),
            Ornament("jianzhi", "Jianzhi", "Lunar New Year: flowers cut from paper for the windows", R.drawable.ornament_jianzhi_light, R.drawable.ornament_jianzhi_dark, 0xFFF9ECE6, 0xFF221516, "50e26d16"),
            Ornament("nowruz", "Nowruz", "The new year of spring: goldfish, sprouts and hyacinths", R.drawable.ornament_nowruz_light, R.drawable.ornament_nowruz_dark, 0xFFF2F5EC, 0xFF141D1A, "a14a782c"),
            Ornament("pysanka", "Pysanky", "Easter: eggs written with wax", R.drawable.ornament_pysanka_light, R.drawable.ornament_pysanka_dark, 0xFFF6F1E4, 0xFF1B1B1C, "e0776573"),
            Ornament("kupala", "Ivana Kupala", "Midsummer: wreaths on the river, a fire and the fern flower", R.drawable.ornament_kupala_light, R.drawable.ornament_kupala_dark, 0xFFECF1EC, 0xFF0F1A20, "c2350e67"),
            Ornament("nyva", "Wheat and storks", "Ukraine's Independence Day", R.drawable.ornament_nyva_light, R.drawable.ornament_nyva_dark, 0xFFEDF3FA, 0xFF111B2C, "da849b44"),
            Ornament("kolam", "Kolam", "Diwali: rice flour drawings and clay lamps", R.drawable.ornament_kolam_light, R.drawable.ornament_kolam_dark, 0xFFF6EFE9, 0xFF1E161F, "921e99a5"),
            Ornament("samhain", "Samhain", "Halloween as it began: lanterns carved of turnips", R.drawable.ornament_samhain_light, R.drawable.ornament_samhain_dark, 0xFFF3EEEA, 0xFF17151D, "c456fedb"),
            Ornament("papel", "Papel picado", "Día de Muertos: cut paper and marigolds", R.drawable.ornament_papel_light, R.drawable.ornament_papel_dark, 0xFFFAF0E8, 0xFF1F171E, "50f2854c"),
        ),
    ),
)

/** Null for "none", and for one that's no longer there. */
fun List<OrnamentGroup>.ornament(id: String?): Ornament? = firstNotNullOfOrNull { group -> group.ornaments.find { it.id == id } }

/** The ornament for all chats at a time, as they change every hour; those of holidays wait for their days. */
fun WallpaperSetting.current(now: LocalDateTime, groups: List<OrnamentGroup>): String? {
    val turns = groups.takeIf { hourly }
        ?.find { group -> group.title != "Holidays" && group.ornaments.any { it.id == id } }
        ?.ornaments
        ?: return id
    val hours = (now.hourSince1970() - since).coerceAtLeast(0)
    return turns[((turns.indexOfFirst { it.id == id } + hours) % turns.size).toInt()].id
}

fun LocalDateTime.hourSince1970(): Long = atZone(ZoneId.systemDefault()).toEpochSecond().floorDiv(3600)
