/*
 * AI-generated: written with Claude Code (Anthropic) on 2026-12-04, reviewed by Hyunwoo Kang.
 */

package com.preppal.app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.preppal.app.dto.CreateGroupRequest;
import com.preppal.app.dto.GroupResponse;
import com.preppal.app.dto.MeResponse;
import com.preppal.app.dto.RegisterRequest;
import com.preppal.app.dto.SearchForm;
import com.preppal.app.dto.StudentResponse;
import com.preppal.studymate.StudyMateApiException;
import com.preppal.studymate.model.RegisteredStudent;
import com.preppal.studymate.model.StudentRegistration;
import com.preppal.studymate.model.StudyGroup;
import com.preppal.studymate.model.TimeSlot;
import com.preppal.studymate.session.ClientState;
import com.preppal.studymate.session.StudyMateSession;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/** Checks that each GroupService method calls the wrapper session with the right values. */
class GroupServiceTest {

  private static final List<TimeSlot> MONDAY =
      List.of(new TimeSlot(DayOfWeek.MONDAY, LocalTime.of(14, 0), LocalTime.of(16, 0)));
  private static final StudyGroup GROUP =
      new StudyGroup(7L, "test-group", "Columbia", "COMS4156", List.of("ab1234"), 4, 1, MONDAY,
          List.of("discussion"), "ONLINE", true);

  private StudyMateSession session;
  private GroupService service;

  @BeforeEach
  void setUp() {
    session = mock(StudyMateSession.class);
    service = new GroupService(session);
  }

  @Test
  void registerPassesAllFieldsAndDropsTheApiKey() {
    when(session.register(any()))
        .thenReturn(new RegisteredStudent(
            5L, "ab1234", "Ann", "a@x.edu", "Columbia", "CS", 3, "secret-key"));

    StudentResponse response =
        service.register(new RegisterRequest("ab1234", "Ann", "a@x.edu", "Columbia", "CS", 3));

    verify(session)
        .register(new StudentRegistration("ab1234", "Ann", "a@x.edu", "Columbia", "CS", 3));
    assertEquals(5L, response.id());
    assertEquals("ab1234", response.studentId());
    assertFalse(response.toString().contains("secret-key"));
  }

  @Test
  void registerTurnsMissingYearIntoZeroSoTheSessionRejectsIt() {
    when(session.register(any()))
        .thenThrow(new IllegalArgumentException("year must be 1 or more."));

    assertThrows(
        IllegalArgumentException.class,
        () -> service.register(
            new RegisterRequest("ab1234", "Ann", "a@x.edu", "Columbia", "CS", null)));

    verify(session)
        .register(new StudentRegistration("ab1234", "Ann", "a@x.edu", "Columbia", "CS", 0));
  }

  @Test
  void meReadsTheSessionStateWithoutTheApiKey() {
    when(session.state()).thenReturn(new ClientState(5L, "ab1234", "secret-key", Set.of(7L)));

    MeResponse me = service.me();

    assertTrue(me.registered());
    assertEquals(5L, me.studentDbId());
    assertEquals("ab1234", me.studentId());
    assertEquals(List.of(7L), me.joinedGroupIds());
    assertFalse(me.toString().contains("secret-key"));
  }

  @Test
  void meForAnUnregisteredClient() {
    when(session.state()).thenReturn(ClientState.empty());

    MeResponse me = service.me();

    assertFalse(me.registered());
    assertNull(me.studentId());
  }

  @Test
  void forgetStudentClearsTheSessionAndReturnsUnregistered() {
    when(session.state()).thenReturn(ClientState.empty());

    MeResponse me = service.forgetStudent();

    InOrder order = inOrder(session);
    order.verify(session).forgetLocalUser();
    order.verify(session).state();
    assertFalse(me.registered());
    assertNull(me.studentId());
    assertEquals(List.of(), me.joinedGroupIds());
  }

  @Test
  void findSavesThePreferenceThenFindsGroups() {
    when(session.findGroups()).thenReturn(List.of(GROUP));

    List<GroupResponse> groups =
        service.findCompatibleGroups(
            new SearchForm("COMS4156", "ONLINE", 4, List.of("collaborative"), MONDAY));

    InOrder order = inOrder(session);
    order.verify(session).savePreference("COMS4156", "ONLINE", 4, List.of("collaborative"), MONDAY);
    order.verify(session).findGroups();
    assertEquals(1, groups.size());
    assertEquals(7L, groups.get(0).groupId());
    assertEquals("test-group", groups.get(0).name());
  }

  @Test
  void findDoesNotSearchWhenSavingThePreferenceFails() {
    when(session.savePreference(any(), any(), any(), any(), any()))
        .thenThrow(new IllegalArgumentException("course is required."));

    assertThrows(
        IllegalArgumentException.class,
        () -> service.findCompatibleGroups(
            new SearchForm(" ", "ONLINE", 4, List.of("focused"), MONDAY)));
    verify(session, never()).findGroups();
  }

  @Test
  void studyStylesAreTheFixedChoices() {
    assertEquals(List.of("collaborative", "focused", "independent"), service.studyStyles());
  }

  @Test
  void findNormalizesStylesBeforeSavingThePreference() {
    when(session.findGroups()).thenReturn(List.of());

    service.findCompatibleGroups(
        new SearchForm("COMS4156", "ONLINE", 4, List.of(" Focused ", "focused", "INDEPENDENT"),
            MONDAY));

    verify(session)
        .savePreference("COMS4156", "ONLINE", 4, List.of("focused", "independent"), MONDAY);
  }

  @Test
  void unknownOrMissingStylesAreRejectedBeforeCallingTheSession() {
    IllegalArgumentException unknown =
        assertThrows(
            IllegalArgumentException.class,
            () -> service.findCompatibleGroups(
                new SearchForm("C", "ONLINE", 4, List.of("discussion"), MONDAY)));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.createStudyGroup(
            new CreateGroupRequest("g", "C", "ONLINE", 4, List.of(), MONDAY)));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.createStudyGroup(
            new CreateGroupRequest("g", "C", "ONLINE", 4, null, MONDAY)));

    assertTrue(unknown.getMessage().contains("collaborative, focused, independent"));
    verifyNoInteractions(session);
  }

  @Test
  void createPassesTheFormToTheSession() {
    when(session.createGroup(any(), any(), anyInt(), any(), any(), any())).thenReturn(GROUP);

    GroupResponse created =
        service.createStudyGroup(
            new CreateGroupRequest("test-group", "COMS4156", "ONLINE", 4, List.of("collaborative"),
                MONDAY));

    verify(session)
        .createGroup("test-group", "COMS4156", 4, MONDAY, List.of("collaborative"), "ONLINE");
    assertEquals(7L, created.groupId());
  }

  @Test
  void createWithoutMaxMembersIsRejectedBeforeCallingTheSession() {
    assertThrows(
        IllegalArgumentException.class,
        () -> service.createStudyGroup(
            new CreateGroupRequest("g", "C", "ONLINE", null, List.of("focused"), MONDAY)));
    verifyNoInteractions(session);
  }

  @Test
  void joinAndLeaveUseTheGroupId() {
    when(session.join(7L)).thenReturn(GROUP);
    when(session.leave(7L)).thenReturn(GROUP);

    assertEquals(7L, service.joinStudyGroup(7L).groupId());
    assertEquals(7L, service.leaveStudyGroup(7L).groupId());

    InOrder order = inOrder(session);
    order.verify(session).join(7L);
    order.verify(session).leave(7L);
  }

  @Test
  void serviceErrorsArePassedThrough() {
    when(session.join(7L)).thenThrow(new StudyMateApiException("joinGroup", 400, "full", null));

    assertThrows(StudyMateApiException.class, () -> service.joinStudyGroup(7L));
  }

  @Test
  void myGroupsAreSortedIds() {
    when(session.joinedGroupIds()).thenReturn(Set.of(9L, 3L, 7L));

    assertEquals(List.of(3L, 7L, 9L), service.myGroups().groupIds());
  }
}
