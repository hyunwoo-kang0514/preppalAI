/*
 * AI-generated: written with Claude Code (Anthropic) on 2026-12-06 from a scenario by
 * Hyunwoo Kang, reviewed by Hyunwoo Kang. See the README section "AI documentation".
 */

package com.preppal.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.preppal.studymate.StudyMateApiException;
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
import org.hamcrest.Matchers;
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
 * End-to-end test of the Study Groups tab: PrepPal's own client code talking to a running
 * StudyMate service over HTTP. Three students use three separate client instances, the same way
 * three laptops would: Harry and Alice each get their own wrapper session and state file, and
 * Jayce uses the whole PrepPal app (its /groups endpoints, service layer and wrapper).
 *
 * <p>How to run: start StudyMate (or use the cloud URL), set STUDYMATE_BASE_URL, then run {@code
 * ./mvnw test -Dtest=PrepPalEndToEndTest -Dsurefire.failIfNoSpecifiedTests=false}. Skipped when
 * STUDYMATE_BASE_URL is missing (e.g. in CI). No Anthropic key is needed: the tutor is not used,
 * so a placeholder key lets the application context start.
 *
 * <p>Writes to the service's database. Every id, course and group name starts with
 * "test-&lt;timestamp&gt;" so runs never collide with each other or with real data.
 */
@SpringBootTest(properties = "spring.ai.anthropic.api-key=test-not-a-real-key")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "STUDYMATE_BASE_URL", matches = "https?://.+")
class PrepPalEndToEndTest {

  private static final String SCHOOL = "Columbia";
  private static final String TIMES_JSON =
      "[{\"day\":\"MONDAY\",\"startTime\":\"14:00\",\"endTime\":\"16:00\"}]";

  /** Jayce's PrepPal instance keeps its state in a fresh temp folder, never in ~/.preppal. */
  @TestConfiguration
  static class JayceInstanceConfig {
    @Bean
    @Primary
    StudyMateSession jayceSession() throws IOException {
      return newInstance("preppal-e2e-jayce");
    }
  }

  @Autowired private MockMvc mockMvc;

  /** A new client instance: its own state file, so its own StudyMate API key. */
  private static StudyMateSession newInstance(String folderPrefix) throws IOException {
    return new StudyMateSession(
        ClientConfig.fromEnvironment().createApi(),
        new ClientStateStore(Files.createTempDirectory(folderPrefix).resolve("state.json")));
  }

  private static StudentRegistration student(String id, String name, int year) {
    return new StudentRegistration(id, name, id + "@example.test", SCHOOL, "CS", year);
  }

  /**
   * Scenario 1 (README section 9.1).
   *
   * <ol>
   *   <li>Harry registers, saves a preference for course A and creates a group for course A.
   *   <li>Alice registers on another instance, saves a preference for course B and creates a group
   *       for course B. Her API key differs from Harry's.
   *   <li>Jayce registers through PrepPal and finds groups with Harry's conditions: exactly one
   *       result, Harry's group.
   *   <li>Jayce joins it: 2/2 members. Alice cannot join the full group (StudyMate 400).
   *   <li>Jayce leaves it: 1/2 members, only Harry is left.
   * </ol>
   */
  @Test
  void threeInstancesRegisterCreateFindJoinAndLeave() throws Exception {
    final String run = "test-" + System.currentTimeMillis();
    final String courseA = run + "-COMS4156";
    final String courseB = run + "-COMS4111";
    final List<TimeSlot> times =
        List.of(new TimeSlot(DayOfWeek.MONDAY, LocalTime.of(14, 0), LocalTime.of(16, 0)));
    final List<String> styles = List.of("focused");

    // 1. Harry: register, save a preference and create a group for course A (max 2 members).
    StudyMateSession harry = newInstance("preppal-e2e-harry");
    harry.register(student(run + "-harry", "Harry", 3));
    harry.savePreference(courseA, "ONLINE", 2, styles, times);
    StudyGroup harrysGroup =
        harry.createGroup(run + "-harrys-group", courseA, 2, times, styles, "ONLINE");
    assertThat(harrysGroup.numMembers()).isEqualTo(1);
    assertThat(harrysGroup.hasMember(run + "-harry")).isTrue();

    // 2. Alice: a different instance, a different course.
    StudyMateSession alice = newInstance("preppal-e2e-alice");
    alice.register(student(run + "-alice", "Alice", 2));
    alice.savePreference(courseB, "ONLINE", 2, styles, times);
    StudyGroup alicesGroup =
        alice.createGroup(run + "-alices-group", courseB, 2, times, styles, "ONLINE");
    assertThat(alicesGroup.numMembers()).isEqualTo(1);
    assertThat(alice.state().apiKey()).isNotEqualTo(harry.state().apiKey());

    // 3. Jayce: register through PrepPal, then search with Harry's conditions.
    mockMvc
        .perform(
            post("/groups/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"studentId\":\"" + run + "-jayce\",\"name\":\"Jayce\","
                        + "\"email\":\"" + run + "-jayce@example.test\",\"school\":\"" + SCHOOL
                        + "\",\"major\":\"CS\",\"year\":4}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.studentId").value(run + "-jayce"))
        .andExpect(jsonPath("$.apiKey").doesNotExist());

    mockMvc
        .perform(
            post("/groups/find")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"course\":\"" + courseA + "\",\"meetingMode\":\"ONLINE\",\"groupSize\":2,"
                        + "\"studyStyles\":[\"focused\"],\"times\":" + TIMES_JSON + "}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].groupId").value(harrysGroup.groupId()))
        .andExpect(jsonPath("$[0].course").value(courseA));

    // 4. Jayce joins Harry's group; the group is now full, so Alice cannot join it.
    mockMvc
        .perform(post("/groups/" + harrysGroup.groupId() + "/join"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.numMembers").value(2));
    mockMvc
        .perform(get("/groups/mine"))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.groupIds", Matchers.contains(harrysGroup.groupId().intValue())));

    StudyMateApiException full =
        assertThrows(StudyMateApiException.class, () -> alice.join(harrysGroup.groupId()));
    assertThat(full.status()).isEqualTo(400);

    // 5. Jayce leaves: back to one member, and only Harry is left.
    mockMvc
        .perform(post("/groups/" + harrysGroup.groupId() + "/leave"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.numMembers").value(1));
    mockMvc
        .perform(get("/groups/mine"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.groupIds").isEmpty());

    StudyGroup afterLeave = harry.findGroups().get(0);
    assertThat(afterLeave.groupId()).isEqualTo(harrysGroup.groupId());
    assertThat(afterLeave.numMembers()).isEqualTo(1);
    assertThat(afterLeave.hasMember(run + "-harry")).isTrue();
    assertThat(afterLeave.hasMember(run + "-jayce")).isFalse();
  }
}
