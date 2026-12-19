package me.singingsandhill.calendar.datedate.domain.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ReleaseNotesTest {

    @Test
    @DisplayName("소식은 최신순이고 key 가 겹치지 않으며 미래 날짜가 없다")
    void newestFirstUniqueAndNotInFuture() {
        List<ReleaseNote> all = ReleaseNotes.ALL;
        assertThat(all).isNotEmpty();
        for (int i = 1; i < all.size(); i++) {
            assertThat(all.get(i - 1).date()).as(all.get(i).key()).isAfterOrEqualTo(all.get(i).date());
        }
        Set<String> keys = new HashSet<>();
        for (ReleaseNote note : all) {
            assertThat(keys.add(note.key())).as("duplicate key %s", note.key()).isTrue();
        }
        assertThat(ReleaseNotes.latestDate())
                .isBeforeOrEqualTo(LocalDate.now(ZoneId.of("Asia/Seoul")));
    }
}
