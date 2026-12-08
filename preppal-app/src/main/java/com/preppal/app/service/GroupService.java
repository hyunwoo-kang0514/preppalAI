/*
 * AI-generated: written with Claude Code (Anthropic) on 2026-12-04, reviewed by Hyunwoo Kang.
 */

package com.preppal.app.service;

import com.preppal.app.dto.CreateGroupRequest;
import com.preppal.app.dto.GroupResponse;
import com.preppal.app.dto.MeResponse;
import com.preppal.app.dto.MyGroupsResponse;
import com.preppal.app.dto.RegisterRequest;
import com.preppal.app.dto.SearchForm;
import com.preppal.app.dto.StudentResponse;
import com.preppal.studymate.model.StudentRegistration;
import com.preppal.studymate.session.StudyMateSession;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Study-group logic of the app. Every StudyMate call goes through {@link StudyMateSession}; this
 * class only turns screen input into wrapper calls and wrapper results into browser DTOs.
 *
 * <p>Errors are not caught here: the wrapper's IllegalArgumentException, IllegalStateException
 * and StudyMateApiException reach {@code ErrorHandler}. Methods are synchronized because the
 * session keeps mutable local state (API key, joined groups) for this instance's single user.
 */
@Service
public class GroupService {

  private final StudyMateSession session;

  public GroupService(StudyMateSession session) {
    this.session = session;
  }

  /** Registers this client's user on StudyMate. The API key is kept by the session only. */
  public synchronized StudentResponse register(RegisterRequest request) {
    StudentRegistration registration =
        new StudentRegistration(
            request.studentId(),
            request.name(),
            request.email(),
            request.school(),
            request.major(),
            request.year() == null ? 0 : request.year());
    return StudentResponse.from(session.register(registration));
  }

  /** Who this client is registered as, without the API key. */
  public synchronized MeResponse me() {
    return MeResponse.from(session.state());
  }

  /**
   * Switches to a new student: this client forgets its current student (API key and joined group
   * ids), so the next user can register. The student stays registered on StudyMate, but this
   * client can no longer act for them, because StudyMate has no login. Safe to repeat.
   */
  public synchronized MeResponse forgetStudent() {
    session.forgetLocalUser();
    return MeResponse.from(session.state());
  }

  /** The study styles users can pick (see {@link StudyStyles}). */
  public List<String> studyStyles() {
    return StudyStyles.ALL;
  }

  /** Saves the conditions as the preference, then asks StudyMate for compatible groups. */
  public synchronized List<GroupResponse> findCompatibleGroups(SearchForm form) {
    List<String> styles = StudyStyles.normalize(form.studyStyles());
    session.savePreference(
        form.course(), form.meetingMode(), form.groupSize(), styles, form.times());
    return GroupResponse.from(session.findGroups());
  }

  /** Creates a group with this client's user as the first member. */
  public synchronized GroupResponse createStudyGroup(CreateGroupRequest request) {
    if (request.maxMembers() == null) {
      throw new IllegalArgumentException("maxMembers is required.");
    }
    List<String> styles = StudyStyles.normalize(request.studyStyles());
    return GroupResponse.from(
        session.createGroup(
            request.name(),
            request.course(),
            request.maxMembers(),
            request.times(),
            styles,
            request.meetingMode()));
  }

  /** Joins the given study group. */
  public synchronized GroupResponse joinStudyGroup(long groupId) {
    return GroupResponse.from(session.join(groupId));
  }

  /** Leaves the given study group. */
  public synchronized GroupResponse leaveStudyGroup(long groupId) {
    return GroupResponse.from(session.leave(groupId));
  }

  /** Ids of the groups joined or created through this client, in ascending order. */
  public synchronized MyGroupsResponse myGroups() {
    return new MyGroupsResponse(session.joinedGroupIds().stream().sorted().toList());
  }
}
