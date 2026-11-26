package tw.poepocket.reader;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.ZoneId;

final class ChronicleSources {
    static final String POELAB = "https://www.poelab.com/";
    static final String PATH_OF_LAB = "https://pathoflab.com/";
    static final String TIMELESS_CALC = "https://timelesscalc.com/";
    static final String VILSOL = "https://vilsol.github.io/timeless-jewels/";
    static final String MAP_REGEX = "https://poe.run/zh-tw/poe1/poe1-maps";

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");

    /** The date of the layout cycle, with the server's 00:00 UTC reset. */
    static LocalDate labyrinthDate(Instant now) {
        return ZonedDateTime.ofInstant(now,TAIPEI).minusHours(8).toLocalDate();
    }

    private ChronicleSources() {}
}
