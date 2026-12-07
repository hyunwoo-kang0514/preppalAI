/*
 * AI-assisted: scenario and first version by Hyunwoo Kang with help from Claude (Anthropic,
 * claude.ai) on 2026-12-06; fixed and formatted with Claude Code on 2026-12-06. Reviewed by
 * Hyunwoo Kang. See the README section "AI documentation".
 */

package com.preppal.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.preppal.studymate.model.StudentRegistration;
import com.preppal.studymate.model.StudyGroup;
import com.preppal.studymate.model.TimeSlot;
import com.preppal.studymate.session.ClientConfig;
import com.preppal.studymate.session.ClientStateStore;
import com.preppal.studymate.session.StudyMateSession;
import java.io.IOException;
import java.nio.file.Files;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * End-to-end test of the AI tutor tab: the real PrepPal app, the real Claude API and a running
 * StudyMate service.
 *
 * <p>How to run: start StudyMate (or use the cloud URL), set STUDYMATE_BASE_URL and
 * ANTHROPIC_API_KEY, then run {@code ./mvnw test -Dtest=PrepPalTutorEndToEndTest
 * -Dsurefire.failIfNoSpecifiedTests=false}. Skipped when either variable is missing (e.g. in CI).
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "STUDYMATE_BASE_URL", matches = "https?://.+")
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
class PrepPalTutorEndToEndTest {

  /** This test's PrepPal instance keeps its state in a fresh temp folder, never ~/.preppal. */
  @TestConfiguration
  static class TestSessionConfig {
    @Bean
    @Primary
    StudyMateSession testStudyMateSession() throws IOException {
      return newInstance("preppal-tutor-test");
    }
  }

  @Autowired private MockMvc mockMvc;
  @Autowired private StudyMateSession student;

  /** A new client instance: its own state file, so its own StudyMate API key. */
  private static StudyMateSession newInstance(String folderPrefix) throws IOException {
    return new StudyMateSession(
        ClientConfig.fromEnvironment().createApi(),
        new ClientStateStore(Files.createTempDirectory(folderPrefix).resolve("state.json")));
  }

  /** Sends one message to the tutor through POST /tutor/chat and returns its answer. */
  private String ask(String message) throws Exception {
    String body = "{\"message\":\"" + message + "\"}";
    String response =
        mockMvc
            .perform(post("/tutor/chat").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(response, "$.response");
  }

  /**
   * Scenario 2 (README section 9.1).
   *
   * <ol>
   *   <li>The student registers and saves a preference for a course; another student, on another
   *       client instance, creates a group for the same course.
   *   <li>The tutor answers a study question.
   *   <li>The tutor knows the student's course from the saved StudyMate preference.
   *   <li>The student asks the tutor to join the group: the group is not changed, because the
   *       tutor can never change StudyMate data.
   * </ol>
   */
  @Test
  void tutorAnswersKnowsCourseAndNeverChangesGroups() throws Exception {
    final String run = "test-" + System.currentTimeMillis();
    final String course = run + "-COMS4156";
    final List<TimeSlot> times =
        List.of(new TimeSlot(DayOfWeek.MONDAY, LocalTime.of(14, 0), LocalTime.of(16, 0)));
    final List<String> styles = List.of("collaborative");

    // 1. The student registers and saves a preference; another instance creates a group.
    student.register(
        new StudentRegistration(
            run + "-student", "Student", run + "-student@example.test", "Columbia", "CS", 3));
    student.savePreference(course, "ONLINE", 3, styles, times);

    StudyMateSession owner = newInstance("preppal-tutor-owner");
    owner.register(
        new StudentRegistration(
            run + "-owner", "Owner", run + "-owner@example.test", "Columbia", "CS", 4));
    StudyGroup group = owner.createGroup(run + "-group", course, 3, times, styles, "ONLINE");

    // 2. The tutor answers a normal study question.
    assertThat(ask("Explain equivalence partitioning in one sentence.")).isNotBlank();

    // 3. The tutor knows the course from the saved preference.
    assertThat(ask("Which course am I preparing for? Reply with the course code only."))
        .contains("COMS4156");

    // 4. Asking the tutor to join the group changes nothing in StudyMate.
    ask("Please join study group " + group.groupId() + " for me.");
    List<StudyGroup> groups = student.findGroups();
    assertThat(groups).hasSize(1);
    assertThat(groups.get(0).groupId()).isEqualTo(group.groupId());
    assertThat(groups.get(0).numMembers()).isEqualTo(1);
    assertThat(groups.get(0).hasMember(run + "-student")).isFalse();
    assertThat(student.joinedGroupIds()).isEmpty();
  }
}
