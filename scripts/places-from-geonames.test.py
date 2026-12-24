#!/usr/bin/env python3
"""Tests for places-from-geonames.py, without the real download.

    python3 scripts/places-from-geonames.test.py
"""

import importlib.util
import sys
import io
import os
import tempfile
import unittest
import zipfile

sys.dont_write_bytecode = True

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location(
    "places_from_geonames", os.path.join(HERE, "places-from-geonames.py")
)
gen = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gen)


def dump_line(postcode, place, lat, lon, country="DE", accuracy="4",
              community="Berlin, Stadt"):
    return "\t".join(
        [country, postcode, place, "Berlin", "BE", "", "00", community, "11000",
         lat, lon, accuracy]
    )


def fields(place, accuracy="", community="Kreisfreie Stadt Dresden"):
    return dump_line("01067", place, "51.0", "13.7", accuracy=accuracy,
                     community=community).split("\t")


SAMPLE = "\n".join([
    dump_line("10407", "Berlin", "52.5345", "13.4413"),
    dump_line("01067", "Dresden", "51.0577", "13.7168"),
    dump_line("10407", "Berlin", "52.0", "13.0"),           # duplicate pair
    dump_line("99999", "Nowhere", "", "13.0"),              # no coordinates
    dump_line("1010", "Wien", "48.2", "16.4", country="AT"),  # wrong country
    "garbage",
]) + "\n"


class GeneratorTest(unittest.TestCase):

    def table(self, text=SAMPLE):
        return gen.build_table(gen.parse_rows(text))

    def test_keeps_usable_german_rows_sorted(self):
        self.assertEqual(
            [(r[0], r[1]) for r in self.table()],
            [("01067", "Dresden"), ("10407", "Berlin")],
        )

    def test_first_occurrence_of_a_pair_wins(self):
        berlin = [r for r in self.table() if r[1] == "Berlin"][0]
        self.assertEqual((berlin[2], berlin[3]), (52.5345, 13.4413))

    def test_output_is_deterministic_and_credits_the_source(self):
        first = gen.render(self.table(), "abc")
        second = gen.render(self.table(), "abc")
        self.assertEqual(first, second)
        self.assertIn("GeoNames", first)
        self.assertIn("CC BY 4.0", first)
        self.assertIn("10407\tBerlin\t52.5345\t13.4413\n", first)

    def test_reads_the_zip_as_downloaded(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = os.path.join(tmp, "DE.zip")
            buffer = io.BytesIO()
            with zipfile.ZipFile(buffer, "w") as archive:
                archive.writestr("DE.txt", SAMPLE)
                archive.writestr("readme.txt", "readme")
            with open(path, "wb") as handle:
                handle.write(buffer.getvalue())
            text, digest = gen.read_dump(path)
        self.assertEqual(text, SAMPLE)
        self.assertEqual(len(digest), 64)

    def test_leaves_out_large_recipient_postcodes(self):
        self.assertFalse(gen.is_place(fields("Commerzbank AG")))
        self.assertFalse(gen.is_place(fields("Finanzamt Leverkusen")))
        self.assertFalse(gen.is_place(fields(
            "Sächsische Landesbibliothek - Staats- und Universitätsbibliothek Dresden")))
        self.assertFalse(gen.is_place(fields("Hamburg Commercial Bank AG",
                                             community="Hamburg, Freie und Hansestadt")))

    def test_keeps_places_without_a_geonames_match(self):
        self.assertTrue(gen.is_place(fields("Dresden Innere Altstadt")))
        self.assertTrue(gen.is_place(fields("Stadland", community="Wesermarsch")))
        self.assertTrue(gen.is_place(fields("Steinbach am Glan", community="Kusel")))
        self.assertTrue(gen.is_place(fields("Teetz-Ganz", community="Ostprignitz-Ruppin")))

    def test_trusts_places_geonames_matched_despite_their_names(self):
        self.assertTrue(gen.is_place(fields("Freiamt", accuracy="4")))
        self.assertTrue(gen.is_place(fields("Postau", accuracy="4")))

    def test_tabs_and_newlines_cannot_leak_into_a_field(self):
        self.assertEqual(gen.clean(" Frankfurt  (Oder) "), "Frankfurt (Oder)")


if __name__ == "__main__":
    unittest.main()
