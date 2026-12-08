/*
 * AI-generated: written with Claude Code (Anthropic) on 2026-12-04, reviewed by Hyunwoo Kang.
 */

package com.preppal.app.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.preppal.app.dto.CreateGroupRequest;
import com.preppal.app.dto.GroupResponse;
import com.preppal.app.dto.MeResponse;
import com.preppal.app.dto.MyGroupsResponse;
import com.preppal.app.dto.RegisterRequest;
import com.preppal.app.dto.SearchForm;
import com.preppal.app.dto.StudentResponse;
import com.preppal.app.service.GroupService;
import com.preppal.studymate.StudyMateApiException;
import com.preppal.studymate.model.TimeSlot;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Checks URLs, methods, JSON in and out, and the error format of the /groups endpoints. */
@WebMvcTest(GroupController.class)
class GroupControllerTest {

  private static final List<TimeSlot> MONDAY =
      List.of(new TimeSlot(DayOfWeek.MONDAY, LocalTime.of(14, 0), LocalTime.of(16, 0)));
  private static final String MONDAY_JSON =
      "[{\"day\":\"MONDAY\",\"startTime\":\"14:00\",\"endTime\":\"16:00\"}]";
  private static final GroupResponse GROUP =
      new GroupResponse(7L, "test-group", "COMS4156", "Columbia", 1, 4, "ONLINE", MONDAY,
          List.of("discussion"), true);

  @Autowired MockMvc mvc;
  @MockitoBean GroupService groupService;

  @Test
  void registerReturns201WithoutApiKey() throws Exception {
    when(groupService.register(any()))
        .thenReturn(new StudentResponse(5L, "ab1234", "Ann", "a@x.edu", "Columbia", "CS", 3));

    mvc.perform(post("/groups/register").contentType(MediaType.APPLICATION_JSON)
            .content("{\"studentId\":\"ab1234\",\"name\":\"Ann\",\"email\":\"a@x.edu\","
                + "\"school\":\"Columbia\",\"major\":\"CS\",\"year\":3}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(5))
        .andExpect(jsonPath("$.studentId").value("ab1234"))
        .andExpect(jsonPath("$.apiKey").doesNotExist())
        .andExpect(content().string(not(containsString("apiKey"))));

    verify(groupService)
        .register(new RegisterRequest("ab1234", "Ann", "a@x.edu", "Columbia", "CS", 3));
  }

  @Test
  void meReturnsStateWithoutApiKey() throws Exception {
    when(groupService.me()).thenReturn(new MeResponse(true, 5L, "ab1234", List.of(7L)));

    mvc.perform(get("/groups/me"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.registered").value(true))
        .andExpect(jsonPath("$.studentId").value("ab1234"))
        .andExpect(jsonPath("$.joinedGroupIds[0]").value(7))
        .andExpect(content().string(not(containsString("apiKey"))));
  }

  @Test
  void forgetReturnsUnregisteredState() throws Exception {
    when(groupService.forgetStudent()).thenReturn(new MeResponse(false, null, null, List.of()));

    mvc.perform(post("/groups/forget"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.registered").value(false))
        .andExpect(jsonPath("$.joinedGroupIds").isEmpty());
    verify(groupService).forgetStudent();
  }

  @Test
  void stylesReturnsTheChoices() throws Exception {
    when(groupService.studyStyles()).thenReturn(List.of("collaborative", "focused"));

    mvc.perform(get("/groups/styles"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[1]").value("focused"));
  }

  @Test
  void findReadsTheFormAndReturnsGroups() throws Exception {
    when(groupService.findCompatibleGroups(any())).thenReturn(List.of(GROUP));

    mvc.perform(post("/groups/find").contentType(MediaType.APPLICATION_JSON)
            .content("{\"course\":\"COMS4156\",\"meetingMode\":\"ONLINE\",\"groupSize\":4,"
                + "\"studyStyles\":[\"discussion\"],\"times\":" + MONDAY_JSON + "}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].groupId").value(7))
        .andExpect(jsonPath("$[0].name").value("test-group"))
        .andExpect(jsonPath("$[0].numMembers").value(1))
        .andExpect(jsonPath("$[0].maxMembers").value(4))
        .andExpect(jsonPath("$[0].schedules[0].day").value("MONDAY"))
        .andExpect(jsonPath("$[0].schedules[0].startTime").value(containsString("14:00")));

    verify(groupService)
        .findCompatibleGroups(
            new SearchForm("COMS4156", "ONLINE", 4, List.of("discussion"), MONDAY));
  }

  @Test
  void createReturns201() throws Exception {
    when(groupService.createStudyGroup(any())).thenReturn(GROUP);

    mvc.perform(post("/groups").contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"test-group\",\"course\":\"COMS4156\",\"meetingMode\":\"ONLINE\","
                + "\"maxMembers\":4,\"studyStyles\":[\"discussion\"],\"times\":"
                + MONDAY_JSON + "}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.groupId").value(7));

    verify(groupService)
        .createStudyGroup(new CreateGroupRequest(
            "test-group", "COMS4156", "ONLINE", 4, List.of("discussion"), MONDAY));
  }

  @Test
  void joinAndLeaveUseThePathId() throws Exception {
    when(groupService.joinStudyGroup(7L)).thenReturn(GROUP);
    when(groupService.leaveStudyGroup(7L)).thenReturn(GROUP);

    mvc.perform(post("/groups/7/join")).andExpect(status().isOk())
        .andExpect(jsonPath("$.groupId").value(7));
    mvc.perform(post("/groups/7/leave")).andExpect(status().isOk())
        .andExpect(jsonPath("$.groupId").value(7));

    verify(groupService).joinStudyGroup(7L);
    verify(groupService).leaveStudyGroup(7L);
  }

  @Test
  void mineReturnsIds() throws Exception {
    when(groupService.myGroups()).thenReturn(new MyGroupsResponse(List.of(3L, 7L)));

    mvc.perform(get("/groups/mine"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.groupIds[1]").value(7));
  }

  @Test
  void serviceStatusIsPassedThroughAsErrorJson() throws Exception {
    when(groupService.joinStudyGroup(7L))
        .thenThrow(new StudyMateApiException("joinGroup", 400, "the group is full", null));

    mvc.perform(post("/groups/7/join"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value(containsString("the group is full")));
  }

  @Test
  void serviceNotFoundStays404() throws Exception {
    when(groupService.leaveStudyGroup(7L))
        .thenThrow(new StudyMateApiException("leaveGroup", 404, "", null));

    mvc.perform(post("/groups/7/leave"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").exists());
  }

  @Test
  void unreachableServiceIs502() throws Exception {
    when(groupService.myGroups())
        .thenThrow(new StudyMateApiException("x", StudyMateApiException.UNREACHABLE, "down", null));

    mvc.perform(get("/groups/mine"))
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.error").value(containsString("could not be reached")));
  }

  @Test
  void badInputIs400() throws Exception {
    when(groupService.findCompatibleGroups(any()))
        .thenThrow(new IllegalArgumentException("course is required."));

    mvc.perform(post("/groups/find").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("course is required."));
  }

  @Test
  void notRegisteredIs409() throws Exception {
    when(groupService.joinStudyGroup(7L))
        .thenThrow(new IllegalStateException(
            "Register first: this client has no StudyMate account yet."));

    mvc.perform(post("/groups/7/join"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value(containsString("Register first")));
  }

  @Test
  void timeSlotEndingBeforeItStartsIs400WithTheReason() throws Exception {
    mvc.perform(post("/groups/find").contentType(MediaType.APPLICATION_JSON)
            .content("{\"course\":\"C\",\"meetingMode\":\"ONLINE\",\"groupSize\":4,"
                + "\"studyStyles\":[\"x\"],\"times\":[{\"day\":\"MONDAY\","
                + "\"startTime\":\"16:00\",\"endTime\":\"14:00\"}]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value(containsString("must start before it ends")));
  }

  @Test
  void malformedJsonIs400() throws Exception {
    mvc.perform(post("/groups").contentType(MediaType.APPLICATION_JSON).content("{not json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").exists());
  }

  @Test
  void nonNumericGroupIdIs400() throws Exception {
    mvc.perform(post("/groups/abc/join"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("groupId must be a number."));
  }
}
