/*
 * AI-generated: written with Claude Code (Anthropic) on 2026-12-04, reviewed by Hyunwoo Kang.
 */

package com.preppal.app.controller;

import com.preppal.app.dto.CreateGroupRequest;
import com.preppal.app.dto.GroupResponse;
import com.preppal.app.dto.MeResponse;
import com.preppal.app.dto.MyGroupsResponse;
import com.preppal.app.dto.RegisterRequest;
import com.preppal.app.dto.SearchForm;
import com.preppal.app.dto.StudentResponse;
import com.preppal.app.service.GroupService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP endpoints of the study-group screen. HTTP only: every method hands its input to
 * {@link GroupService} and returns the result; errors are turned into {"error": "..."} by
 * {@link ErrorHandler}.
 */
@RestController
@RequestMapping("/groups")
public class GroupController {

  private final GroupService groupService;

  public GroupController(GroupService groupService) {
    this.groupService = groupService;
  }

  /** POST /groups/register: register this client's user on StudyMate. */
  @PostMapping("/register")
  @ResponseStatus(HttpStatus.CREATED)
  public StudentResponse register(@RequestBody RegisterRequest request) {
    return groupService.register(request);
  }

  /** GET /groups/me: whether and as whom this client is registered. */
  @GetMapping("/me")
  public MeResponse me() {
    return groupService.me();
  }

  /** POST /groups/forget: forget this client's student so another student can register. */
  @PostMapping("/forget")
  public MeResponse forgetStudent() {
    return groupService.forgetStudent();
  }

  /** GET /groups/styles: the study styles users can pick. */
  @GetMapping("/styles")
  public List<String> studyStyles() {
    return groupService.studyStyles();
  }

  /** POST /groups/find: save the conditions as the preference and find up to 3 groups. */
  @PostMapping("/find")
  public List<GroupResponse> findCompatibleGroups(@RequestBody SearchForm form) {
    return groupService.findCompatibleGroups(form);
  }

  /** POST /groups: create a group with this user as the first member. */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public GroupResponse createStudyGroup(@RequestBody CreateGroupRequest request) {
    return groupService.createStudyGroup(request);
  }

  /** POST /groups/{groupId}/join: join the given study group. */
  @PostMapping("/{groupId}/join")
  public GroupResponse joinStudyGroup(@PathVariable long groupId) {
    return groupService.joinStudyGroup(groupId);
  }

  /** POST /groups/{groupId}/leave: leave the given study group. */
  @PostMapping("/{groupId}/leave")
  public GroupResponse leaveStudyGroup(@PathVariable long groupId) {
    return groupService.leaveStudyGroup(groupId);
  }

  /** GET /groups/mine: ids of the groups joined or created through this client. */
  @GetMapping("/mine")
  public MyGroupsResponse myGroups() {
    return groupService.myGroups();
  }
}
