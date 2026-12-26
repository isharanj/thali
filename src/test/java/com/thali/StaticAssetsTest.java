package com.thali;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * No browser needed: catches the most common frontend mistakes at build time. Every local script, stylesheet and
 * module import must point at a file that exists, and no page may use innerHTML (the XSS door).
 * Libraries in js/vendor are other people's code and are not checked, only that they are there.
 */
class StaticAssetsTest {

    private static final Path STATIC = Path.of("src/main/resources/static");
    private static final Path VENDOR = STATIC.resolve("js/vendor");
    private static final Pattern HTML_REFERENCE = Pattern.compile("(?:src|href)=\"(/[^\"#?]+)");
    private static final Pattern MODULE_IMPORT = Pattern.compile("from\\s+'(/[^']+)'");
    private static final Pattern PAGE_LINK = Pattern.compile("href=\"(/[^\"#?]+\\.html)");

    private static List<Path> files(String extension) throws IOException {
        try (Stream<Path> walk = Files.walk(STATIC)) {
            return walk.filter(path -> path.toString().endsWith(extension) && !path.startsWith(VENDOR)).toList();
        }
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static List<String> matches(Pattern pattern, String text) {
        List<String> found = new ArrayList<>();
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return found;
    }

    private static boolean exists(String webPath) {
        return Files.exists(STATIC.resolve(webPath.substring(1)));
    }

    @Test
    void thereAreHtmlPagesToCheck() throws IOException {
        assertThat(files(".html")).hasSizeGreaterThanOrEqualTo(9);
        assertThat(files(".js")).hasSizeGreaterThanOrEqualTo(10);
    }

    @Test
    void everyScriptStylesheetAndLinkInEveryPageExists() throws IOException {
        for (Path page : files(".html")) {
            for (String reference : matches(HTML_REFERENCE, read(page))) {
                assertThat(exists(reference)).as("%s references %s", page.getFileName(), reference).isTrue();
            }
        }
    }

    @Test
    void everyModuleImportInEveryScriptExists() throws IOException {
        for (Path script : files(".js")) {
            for (String module : matches(MODULE_IMPORT, read(script))) {
                assertThat(exists(module)).as("%s imports %s", script.getFileName(), module).isTrue();
            }
        }
    }

    @Test
    void pagesLinkedFromScriptsExist() throws IOException {
        for (Path script : files(".js")) {
            for (String page : matches(Pattern.compile("['\"`](/[a-z]+\\.html)"), read(script))) {
                assertThat(exists(page)).as("%s links to %s", script.getFileName(), page).isTrue();
            }
        }
    }

    @Test
    void everyPageHasTheBasicsForMobile() throws IOException {
        for (Path page : files(".html")) {
            String html = read(page);
            assertThat(html).as(page.getFileName().toString()).contains("<meta name=\"viewport\"").contains("lang=\"en\"").contains("<title>");
        }
    }

    @Test
    void dataIsNeverInsertedAsHtml() throws IOException {
        // Restaurant names, notes and addresses are typed by users. innerHTML / insertAdjacentHTML / document.write would run
        // any <script> in them; the code builds elements and sets textContent instead.
        for (Path script : files(".js")) {
            String code = read(script);
            assertThat(code).as(script.getFileName().toString()).doesNotContain("innerHTML").doesNotContain("insertAdjacentHTML")
                .doesNotContain("document.write").doesNotContain("outerHTML").doesNotContain("eval(");
        }
    }

    /** Leaflet treats a string label as HTML, so names must be handed over as elements. */
    @Test
    void mapLabelsAreNeverGivenAsStrings() throws IOException {
        String code = read(STATIC.resolve("js/tracking-map.js"));

        assertThat(matches(Pattern.compile("(bindTooltip|bindPopup)\\("), code)).hasSize(1);
        assertThat(code).contains("bindTooltip(h('span'").contains("html: icon(");
    }

    @Test
    void noSecretsAreEmbeddedInTheFrontend() throws IOException {
        for (Path path : Stream.concat(files(".js").stream(), files(".html").stream()).toList()) {
            assertThat(read(path)).as(path.getFileName().toString()).doesNotContainIgnoringCase("key_secret").doesNotContainIgnoringCase("webhook_secret");
        }
    }

    @Test
    void everyPageLoadsItsOwnModuleScript() throws IOException {
        for (Path page : files(".html")) {
            assertThat(read(page)).as(page.getFileName().toString()).contains("type=\"module\"");
        }
    }
}
