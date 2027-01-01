/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.wallpaper

import androidx.annotation.DrawableRes
import io.element.android.libraries.matrix.ui.R

/** An ornament for the background of chats: one seamless tile, three pixels to a dp. */
data class Ornament(
    val id: String,
    val title: String,
    val about: String,
    @DrawableRes val light: Int,
    @DrawableRes val dark: Int,
)

data class OrnamentGroup(val title: String, val ornaments: List<Ornament>)

/** The same as in the web app: drawn by ornaments/make.py of telemat-server. */
val ORNAMENTS = listOf(
    OrnamentGroup(
        title = "Ukraine",
        ornaments = listOf(
            Ornament("petrykivka", "Petrykivka", "Flowers of brush strokes, from the village of Petrykivka", R.drawable.ornament_petrykivka_light, R.drawable.ornament_petrykivka_dark),
            Ornament("pryimachenko", "Pryimachenko", "A beast and a bird in the spirit of Maria Pryimachenko", R.drawable.ornament_pryimachenko_light, R.drawable.ornament_pryimachenko_dark),
            Ornament("vyshyvanka", "Vyshyvanka", "The embroidered shirt, in cross-stitch", R.drawable.ornament_vyshyvanka_light, R.drawable.ornament_vyshyvanka_dark),
            Ornament("rushnyk", "Rushnyk", "The tree of life with two birds, on an embroidered cloth", R.drawable.ornament_rushnyk_light, R.drawable.ornament_rushnyk_dark),
        ),
    ),
    OrnamentGroup(
        title = "Carpets",
        ornaments = listOf(
            Ornament("bukhara", "Bukhara", "The octagons of a Turkmen carpet", R.drawable.ornament_bukhara_light, R.drawable.ornament_bukhara_dark),
            Ornament("persian", "Persian garden", "Palmettes, vines and the curved leaf, boteh", R.drawable.ornament_persian_light, R.drawable.ornament_persian_dark),
            Ornament("kilim", "Kilim", "Anatolian medallions with ram's horns", R.drawable.ornament_kilim_light, R.drawable.ornament_kilim_dark),
            Ornament("suzani", "Suzani", "Embroidered suns and pomegranates of Uzbekistan", R.drawable.ornament_suzani_light, R.drawable.ornament_suzani_dark),
        ),
    ),
    OrnamentGroup(
        title = "Around the world",
        ornaments = listOf(
            Ornament("zellige", "Zellige", "Moroccan stars of cut tiles", R.drawable.ornament_zellige_light, R.drawable.ornament_zellige_dark),
            Ornament("jali", "Jali", "A pierced stone screen of Mughal India", R.drawable.ornament_jali_light, R.drawable.ornament_jali_dark),
            Ornament("seigaiha", "Seigaiha", "The waves of a calm sea, Japan", R.drawable.ornament_seigaiha_light, R.drawable.ornament_seigaiha_dark),
            Ornament("azulejo", "Azulejo", "Painted tiles of Portugal", R.drawable.ornament_azulejo_light, R.drawable.ornament_azulejo_dark),
            Ornament("kente", "Kente", "Woven strips of Ghana", R.drawable.ornament_kente_light, R.drawable.ornament_kente_dark),
            Ornament("andes", "Andes", "The stepped cross of Andean weaving", R.drawable.ornament_andes_light, R.drawable.ornament_andes_dark),
        ),
    ),
    OrnamentGroup(
        title = "Nature",
        ornaments = listOf(
            Ornament("meadow", "Meadow", "Poppies, cornflowers, camomile and wheat", R.drawable.ornament_meadow_light, R.drawable.ornament_meadow_dark),
            Ornament("forest", "Forest", "Spruces, ferns, mushrooms and acorns", R.drawable.ornament_forest_light, R.drawable.ornament_forest_dark),
            Ornament("sea", "Sea", "Fish, shells and seaweed", R.drawable.ornament_sea_light, R.drawable.ornament_sea_dark),
        ),
    ),
    OrnamentGroup(
        title = "Technology",
        ornaments = listOf(
            Ornament("circuit", "Circuit", "A circuit board laid out like a carpet", R.drawable.ornament_circuit_light, R.drawable.ornament_circuit_dark),
            Ornament("robots", "Robots", "A woven row of robots", R.drawable.ornament_robots_light, R.drawable.ornament_robots_dark),
            Ornament("orbits", "Orbits", "Planets, rockets and stars", R.drawable.ornament_orbits_light, R.drawable.ornament_orbits_dark),
        ),
    ),
    OrnamentGroup(
        title = "For fun",
        ornaments = listOf(
            Ornament("cats", "Cats", "They own the carpet", R.drawable.ornament_cats_light, R.drawable.ornament_cats_dark),
            Ornament("varenyky", "Varenyky", "Dumplings with character, and cherries", R.drawable.ornament_varenyky_light, R.drawable.ornament_varenyky_dark),
        ),
    ),
    OrnamentGroup(
        title = "Holidays",
        ornaments = listOf(
            Ornament("korovai", "Korovai", "A birthday: the festive bread of Ukraine, and candles", R.drawable.ornament_korovai_light, R.drawable.ornament_korovai_dark),
            Ornament("malanka", "Malanka", "New Year: the masked goat goes from house to house", R.drawable.ornament_malanka_light, R.drawable.ornament_malanka_dark),
            Ornament("pavuk", "Christmas spider", "Christmas: the spider whose web turned to silver, and straw pavuky", R.drawable.ornament_pavuk_light, R.drawable.ornament_pavuk_dark),
            Ornament("jianzhi", "Jianzhi", "Lunar New Year: flowers cut from paper for the windows", R.drawable.ornament_jianzhi_light, R.drawable.ornament_jianzhi_dark),
            Ornament("nowruz", "Nowruz", "The new year of spring: goldfish, sprouts and hyacinths", R.drawable.ornament_nowruz_light, R.drawable.ornament_nowruz_dark),
            Ornament("pysanka", "Pysanky", "Easter: eggs written with wax", R.drawable.ornament_pysanka_light, R.drawable.ornament_pysanka_dark),
            Ornament("kupala", "Ivana Kupala", "Midsummer: wreaths on the river, a fire and the fern flower", R.drawable.ornament_kupala_light, R.drawable.ornament_kupala_dark),
            Ornament("nyva", "Wheat and storks", "Ukraine's Independence Day", R.drawable.ornament_nyva_light, R.drawable.ornament_nyva_dark),
            Ornament("kolam", "Kolam", "Diwali: rice flour drawings and clay lamps", R.drawable.ornament_kolam_light, R.drawable.ornament_kolam_dark),
            Ornament("samhain", "Samhain", "Halloween as it began: lanterns carved of turnips", R.drawable.ornament_samhain_light, R.drawable.ornament_samhain_dark),
            Ornament("papel", "Papel picado", "Día de Muertos: cut paper and marigolds", R.drawable.ornament_papel_light, R.drawable.ornament_papel_dark),
        ),
    ),
)

private val byId = ORNAMENTS.flatMap { it.ornaments }.associateBy { it.id }

/** Null for "none", and for those of a newer version. */
fun ornament(id: String?): Ornament? = byId[id]
