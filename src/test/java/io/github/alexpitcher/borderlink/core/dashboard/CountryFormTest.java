package io.github.alexpitcher.borderlink.core.dashboard;

import static io.github.alexpitcher.borderlink.core.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.dashboard.CountryForm.Problem;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.Flag;
import java.util.List;
import org.junit.jupiter.api.Test;

class CountryFormTest {

    private static CountryForm valid() {
        CountryForm f = CountryForm.blank();
        f.name = "New Meridia";
        f.demonym = "Meridian";
        f.setCode("nm");
        return f;
    }

    @Test
    void aBlankFormNeedsNameDemonymAndCode() {
        var c = CountryForm.blank().check();
        assertFalse(c.ok());
        assertTrue(c.problems().containsAll(List.of(Problem.NAME_EMPTY, Problem.DEMONYM_EMPTY, Problem.CODE_BAD)));
    }

    @Test
    void aFilledFormBuildsACountryWithDefaults() {
        var c = valid().check();
        assertTrue(c.ok(), c.problems().toString());
        assertEquals("New Meridia", c.country().displayName());
        assertEquals("NM", c.country().code());
        assertEquals(365, c.country().passportValidityDays());
        assertEquals(List.of("en"), c.country().languages());
        assertTrue(c.country().selfServiceIssuance());
    }

    @Test
    void codeIsUpperCasedStrippedAndCapped() {
        CountryForm f = CountryForm.blank();
        f.setCode("a-b c12345");
        assertEquals("ABC1", f.code);
        f.setCode(null);
        assertEquals("", f.code);
    }

    @Test
    void validityMustBeAWholeNumberInRange() {
        CountryForm f = valid();
        for (String bad : new String[]{"", "abc", "0", "-3", "3651", "1.5"}) {
            f.validityText = bad;
            assertTrue(f.check().problems().contains(Problem.VALIDITY_BAD), bad);
        }
        f.validityText = " 30 ";
        assertTrue(f.check().ok());
    }

    @Test
    void languagesKeepOrderAndRespectTheLimit() {
        CountryForm f = valid();
        f.toggleLanguage("fr");
        f.toggleLanguage("de");
        assertEquals(List.of("en", "fr", "de"), f.languages);
        f.moveLanguageUp("de");
        assertEquals(List.of("en", "de", "fr"), f.languages);
        f.moveLanguageDown("en");
        assertEquals(List.of("de", "en", "fr"), f.languages);
        f.moveLanguageUp("de");
        assertEquals("de", f.languages.get(0));
        f.toggleLanguage("it");
        f.toggleLanguage("es");
        assertEquals(CountryForm.MAX_LANGUAGES, f.languages.size());
        f.toggleLanguage("de");
        f.toggleLanguage("en");
        f.toggleLanguage("fr");
        f.toggleLanguage("it");
        assertTrue(f.languages.isEmpty());
        assertTrue(f.check().problems().contains(Problem.LANGUAGE_NONE));
    }

    @Test
    void flagColoursStayWithinOneToFour() {
        CountryForm f = valid();
        f.removeFlagColour(0);
        assertEquals(1, f.flagColours.size());
        for (int i = 0; i < 6; i++) f.addFlagColour(0x112233 + i);
        assertEquals(4, f.flagColours.size());
        f.setFlagColour(1, 0xABCDEF);
        assertEquals(0xABCDEF, f.flagColours.get(1));
    }

    @Test
    void aCrossFlagAlwaysHasAFieldAndACross() {
        CountryForm f = valid();
        f.cycleFlagPattern();
        f.cycleFlagPattern();
        assertEquals(Flag.Pattern.CROSS, f.flagPattern);
        assertTrue(f.flagColours.size() >= 2);
        assertTrue(f.check().ok());
    }

    @Test
    void aUnionFlagAlwaysHasAFieldAndTwoStripeColours() {
        CountryForm f = valid();
        for (int i = 0; i < 3; i++) f.cycleFlagPattern();
        assertEquals(Flag.Pattern.UNION, f.flagPattern);
        assertTrue(f.flagColours.size() >= 3);
        assertEquals(3, f.flagPreview().colours().size());
        assertTrue(f.check().ok());
        f.removeFlagColour(2);
        f.removeFlagColour(1);
        assertTrue(f.flagPreview().colours().size() >= 3, "a half-edited union flag still draws");
        assertTrue(f.check().ok());
    }

    @Test
    void hexColoursParseInTheFormsPeopleType() {
        assertEquals(0xE5484D, CountryForm.parseColour("#E5484D"));
        assertEquals(0xE5484D, CountryForm.parseColour("e5484d"));
        assertEquals(0xAABBCC, CountryForm.parseColour("#abc"));
        assertEquals(-1, CountryForm.parseColour("#12345"));
        assertEquals(-1, CountryForm.parseColour("zzzzzz"));
        assertEquals(-1, CountryForm.parseColour(null));
        assertEquals("#00FF7F", CountryForm.hex(0x00FF7F));
    }

    @Test
    void editingAnExistingCountryKeepsItsIdAndUnseenPolicyFields() {
        var f = CountryForm.of(AURELIA);
        assertFalse(f.creating());
        assertEquals(AUR, f.existingId());
        var c = f.check();
        assertTrue(c.ok(), c.problems().toString());
        assertEquals(AURELIA.entry(), c.country().entry());
        assertFalse(f.differsFrom(c.country()));
        f.name = "Aurelia Prime";
        assertTrue(f.differsFrom(AURELIA));
    }

    @Test
    void visaFreeListOnlyCountsInAgreementsMode() {
        CountryForm f = valid();
        f.toggleVisaFree(BOR);
        assertTrue(f.check().country().entry().visaFreeFrom().isEmpty(), "OPEN mode ignores the list");
        f.mode = EntryPolicy.Mode.AGREEMENTS;
        assertEquals(java.util.Set.of(BOR), f.check().country().entry().visaFreeFrom());
        f.toggleVisaFree(BOR);
        assertTrue(f.check().country().entry().visaFreeFrom().isEmpty());
    }

    @Test
    void codesAreSuggestedFromNames() {
        assertEquals("NM", CountryForm.suggestCode("New Meridia"));
        assertEquals("FRA", CountryForm.suggestCode("France"));
        assertEquals("", CountryForm.suggestCode("X"));
        assertEquals("", CountryForm.suggestCode("   "));
    }

    @Test
    void overlongNamesAreRefused() {
        CountryForm f = valid();
        f.name = "x".repeat(CountryForm.MAX_NAME + 1);
        assertTrue(f.check().problems().contains(Problem.NAME_LONG));
    }
}
