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
 * An ornament for the background of chats: one seamless tile, three pixels to a dp, a pattern on the app's own colours.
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
    val version: String,
)

data class OrnamentGroup(val title: String, val ornaments: List<Ornament>)

/** Those that came with the app, drawn by ornaments/make.py of telemat-server; [Ornaments] has the newest. */
internal val BUILT_IN_ORNAMENTS = listOf(
    OrnamentGroup(
        title = "Carpets",
        ornaments = listOf(
            Ornament("persian", "Persian garden", "Palmettes, vines and the curved leaf, boteh", R.drawable.ornament_persian_light, R.drawable.ornament_persian_dark, "14a4d1bf"),
            Ornament("bukhara", "Bukhara", "The octagons of a Turkmen carpet", R.drawable.ornament_bukhara_light, R.drawable.ornament_bukhara_dark, "887062ea"),
            Ornament("kilim", "Kilim", "Anatolian medallions with ram's horns", R.drawable.ornament_kilim_light, R.drawable.ornament_kilim_dark, "94a08f08"),
            Ornament("suzani", "Suzani", "Embroidered suns and pomegranates of Uzbekistan", R.drawable.ornament_suzani_light, R.drawable.ornament_suzani_dark, "0c81a6b4"),
            Ornament("shyrdak", "Shyrdak", "Ram's horns on Kyrgyz felt", R.drawable.ornament_shyrdak_light, R.drawable.ornament_shyrdak_dark, "00c37589"),
            Ornament("beniourain", "Beni Ourain", "Diamonds of undyed wool from the Atlas mountains", R.drawable.ornament_beniourain_light, R.drawable.ornament_beniourain_dark, "3809729b"),
        ),
    ),
    OrnamentGroup(
        title = "Simple",
        ornaments = listOf(
            Ornament("cosy", "Cosy evening", "Tea, letters, yarn and the moon", R.drawable.ornament_cosy_light, R.drawable.ornament_cosy_dark, "5b9d2171"),
            Ornament("leaves", "Leaves", "Climbing stems", R.drawable.ornament_leaves_light, R.drawable.ornament_leaves_dark, "13a610b3"),
            Ornament("dunes", "Dunes", "Lines the wind leaves in sand", R.drawable.ornament_dunes_light, R.drawable.ornament_dunes_dark, "51028a8e"),
        ),
    ),
    OrnamentGroup(
        title = "Asia",
        ornaments = listOf(
            Ornament("seigaiha", "Seigaiha", "The waves of a calm sea, Japan", R.drawable.ornament_seigaiha_light, R.drawable.ornament_seigaiha_dark, "404002bc"),
            Ornament("asanoha", "Asanoha", "Hemp leaves of Japan, for children to grow as fast", R.drawable.ornament_asanoha_light, R.drawable.ornament_asanoha_dark, "3c8d99dc"),
            Ornament("clouds", "Lucky clouds", "Clouds of good fortune, China", R.drawable.ornament_clouds_light, R.drawable.ornament_clouds_dark, "935ea363"),
            Ornament("bojagi", "Bojagi", "A gift cloth pieced of silk, Korea", R.drawable.ornament_bojagi_light, R.drawable.ornament_bojagi_dark, "34d22064"),
            Ornament("jali", "Jali", "A pierced stone screen of Mughal India", R.drawable.ornament_jali_light, R.drawable.ornament_jali_dark, "32cfb6ad"),
            Ornament("blockprint", "Block print", "Small flowers stamped by hand in Jaipur, India", R.drawable.ornament_blockprint_light, R.drawable.ornament_blockprint_dark, "856346b1"),
            Ornament("dongson", "Đông Sơn", "The sun and the herons of Vietnam's bronze drums", R.drawable.ornament_dongson_light, R.drawable.ornament_dongson_dark, "f224ef0b"),
            Ornament("ikat", "Ikat", "The cloth of clouds, Uzbekistan", R.drawable.ornament_ikat_light, R.drawable.ornament_ikat_dark, "1a6ef160"),
            Ornament("kawung", "Kawung", "Palm fruit in the batik of Java", R.drawable.ornament_kawung_light, R.drawable.ornament_kawung_dark, "faf9e7ed"),
            Ornament("iznik", "Iznik", "Tulips and carnations on Ottoman tiles", R.drawable.ornament_iznik_light, R.drawable.ornament_iznik_dark, "693967d4"),
            Ornament("borjgali", "Borjgali", "The turning sun of Georgia, and grapevine", R.drawable.ornament_borjgali_light, R.drawable.ornament_borjgali_dark, "e85bf38d"),
        ),
    ),
    OrnamentGroup(
        title = "Europe",
        ornaments = listOf(
            Ornament("azulejo", "Azulejo", "Painted tiles of Portugal", R.drawable.ornament_azulejo_light, R.drawable.ornament_azulejo_dark, "3b4ba55d"),
            Ornament("celtic", "Celtic knots", "Rings woven over and under, and triskeles", R.drawable.ornament_celtic_light, R.drawable.ornament_celtic_dark, "a7631563"),
            Ornament("meander", "Meander", "The key, waves and laurel of Greek pottery", R.drawable.ornament_meander_light, R.drawable.ornament_meander_dark, "14eeb47d"),
            Ornament("selburose", "Selburose", "The knitted rose of Selbu, Norway", R.drawable.ornament_selburose_light, R.drawable.ornament_selburose_dark, "ba210dac"),
        ),
    ),
    OrnamentGroup(
        title = "Africa",
        ornaments = listOf(
            Ornament("zellige", "Zellige", "Moroccan stars of cut tiles", R.drawable.ornament_zellige_light, R.drawable.ornament_zellige_dark, "27e8358d"),
            Ornament("kente", "Kente", "Woven strips of Ghana", R.drawable.ornament_kente_light, R.drawable.ornament_kente_dark, "54a1ea38"),
            Ornament("bogolan", "Bogolan", "Signs painted with river mud, Mali", R.drawable.ornament_bogolan_light, R.drawable.ornament_bogolan_dark, "17ee1258"),
            Ornament("ndebele", "Ndebele", "Painted houses of South Africa", R.drawable.ornament_ndebele_light, R.drawable.ornament_ndebele_dark, "ea9a4ed9"),
        ),
    ),
    OrnamentGroup(
        title = "The Americas and the Pacific",
        ornaments = listOf(
            Ornament("andes", "Andes", "The stepped cross of Andean weaving", R.drawable.ornament_andes_light, R.drawable.ornament_andes_dark, "1bb8c279"),
            Ornament("otomi", "Otomi", "Embroidered animals of Tenango, Mexico", R.drawable.ornament_otomi_light, R.drawable.ornament_otomi_dark, "78d8b088"),
            Ornament("siapo", "Siapo", "Bark cloth of Samoa, with breadfruit leaves", R.drawable.ornament_siapo_light, R.drawable.ornament_siapo_dark, "48490a03"),
        ),
    ),
    OrnamentGroup(
        title = "Ukraine",
        ornaments = listOf(
            Ornament("petrykivka", "Petrykivka", "Flowers of brush strokes, from the village of Petrykivka", R.drawable.ornament_petrykivka_light, R.drawable.ornament_petrykivka_dark, "bd4d3029"),
            Ornament("pryimachenko", "Pryimachenko", "A beast and a bird in the spirit of Maria Pryimachenko", R.drawable.ornament_pryimachenko_light, R.drawable.ornament_pryimachenko_dark, "7666984b"),
            Ornament("vyshyvanka", "Vyshyvanka", "The embroidered shirt, in cross-stitch", R.drawable.ornament_vyshyvanka_light, R.drawable.ornament_vyshyvanka_dark, "4d3cdea4"),
            Ornament("rushnyk", "Rushnyk", "The tree of life with two birds, on an embroidered cloth", R.drawable.ornament_rushnyk_light, R.drawable.ornament_rushnyk_dark, "f3d5dde6"),
        ),
    ),
    OrnamentGroup(
        title = "Nature",
        ornaments = listOf(
            Ornament("meadow", "Meadow", "Poppies, cornflowers, camomile and wheat", R.drawable.ornament_meadow_light, R.drawable.ornament_meadow_dark, "3233727c"),
            Ornament("forest", "Forest", "Spruces, ferns, mushrooms and acorns", R.drawable.ornament_forest_light, R.drawable.ornament_forest_dark, "76ef0786"),
            Ornament("sea", "Sea", "Fish, shells and seaweed", R.drawable.ornament_sea_light, R.drawable.ornament_sea_dark, "f6f79eeb"),
        ),
    ),
    OrnamentGroup(
        title = "Technology",
        ornaments = listOf(
            Ornament("circuit", "Circuit", "A circuit board laid out like a carpet", R.drawable.ornament_circuit_light, R.drawable.ornament_circuit_dark, "d5a763ed"),
            Ornament("robots", "Robots", "A woven row of robots", R.drawable.ornament_robots_light, R.drawable.ornament_robots_dark, "f7708b49"),
            Ornament("orbits", "Orbits", "Planets, rockets and stars", R.drawable.ornament_orbits_light, R.drawable.ornament_orbits_dark, "28cfd349"),
        ),
    ),
    OrnamentGroup(
        title = "For fun",
        ornaments = listOf(
            Ornament("cats", "Cats", "They own the carpet", R.drawable.ornament_cats_light, R.drawable.ornament_cats_dark, "f6ce451e"),
            Ornament("varenyky", "Varenyky", "Dumplings with character, and cherries", R.drawable.ornament_varenyky_light, R.drawable.ornament_varenyky_dark, "1adc4975"),
        ),
    ),
    OrnamentGroup(
        title = "Holidays",
        ornaments = listOf(
            Ornament("korovai", "Korovai", "A birthday: the festive bread of Ukraine, and candles", R.drawable.ornament_korovai_light, R.drawable.ornament_korovai_dark, "6e2011b8"),
            Ornament("malanka", "Malanka", "New Year: the masked goat goes from house to house", R.drawable.ornament_malanka_light, R.drawable.ornament_malanka_dark, "a2588296"),
            Ornament("pavuk", "Christmas spider", "Christmas: the spider whose web turned to silver, and straw pavuky", R.drawable.ornament_pavuk_light, R.drawable.ornament_pavuk_dark, "da991609"),
            Ornament("jianzhi", "Jianzhi", "Lunar New Year: flowers cut from paper for the windows", R.drawable.ornament_jianzhi_light, R.drawable.ornament_jianzhi_dark, "0dcdae62"),
            Ornament("nowruz", "Nowruz", "The new year of spring: goldfish, sprouts and hyacinths", R.drawable.ornament_nowruz_light, R.drawable.ornament_nowruz_dark, "017afe6c"),
            Ornament("pysanka", "Pysanky", "Easter: eggs written with wax", R.drawable.ornament_pysanka_light, R.drawable.ornament_pysanka_dark, "9cd94288"),
            Ornament("kupala", "Ivana Kupala", "Midsummer: wreaths on the river, a fire and the fern flower", R.drawable.ornament_kupala_light, R.drawable.ornament_kupala_dark, "c788b361"),
            Ornament("nyva", "Wheat and storks", "Ukraine's Independence Day", R.drawable.ornament_nyva_light, R.drawable.ornament_nyva_dark, "e436f173"),
            Ornament("kolam", "Kolam", "Diwali: rice flour drawings and clay lamps", R.drawable.ornament_kolam_light, R.drawable.ornament_kolam_dark, "dce90e07"),
            Ornament("samhain", "Samhain", "Halloween as it began: lanterns carved of turnips", R.drawable.ornament_samhain_light, R.drawable.ornament_samhain_dark, "df27aeb8"),
            Ornament("papel", "Papel picado", "Día de Muertos: cut paper and marigolds", R.drawable.ornament_papel_light, R.drawable.ornament_papel_dark, "6ae63635"),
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
