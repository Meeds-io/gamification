/*
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2020 - 2027 Meeds Association contact@meeds.io
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 */
package io.meeds.gamification.mcp;

import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.manager.IdentityManager;

import io.meeds.gamification.model.Announcement;
import io.meeds.gamification.model.RuleDTO;
import io.meeds.gamification.service.AnnouncementService;
import io.meeds.gamification.service.RuleService;
import io.meeds.mcp.server.plugin.McpToolCallPrecheck;
import io.meeds.mcp.server.util.McpToolRights;

/**
 * Refuses the deletion of a quest, or the cancellation of an announcement,
 * before its user is asked to approve it, when they have no right to make it
 * (EXO-98516). It changes nothing and replaces no check: the services read the
 * right again when the call runs.
 */
@Service(GamificationRightsPrecheck.BEAN_NAME)
@Profile("mcp-server")
public class GamificationRightsPrecheck implements McpToolCallPrecheck {

  /** The bean's name, unique across the add-ons' prechecks. */
  public static final String        BEAN_NAME           = "gamificationRightsPrecheck";

  private static final String       DELETE_QUEST        = "delete_quest";

  private static final String       CANCEL_ANNOUNCEMENT = "cancel_quest_announcement";

  private static final Set<String>  TOOLS               = Set.of(DELETE_QUEST, CANCEL_ANNOUNCEMENT);

  private final RuleService         ruleService;

  private final AnnouncementService announcementService;

  private final IdentityManager     identityManager;

  /**
   * @param ruleService reads the quests and the user's rights on them
   * @param announcementService reads the announcements
   * @param identityManager reads the user's identity, which an announcement
   *          names its author by
   */
  @Autowired
  public GamificationRightsPrecheck(RuleService ruleService,
                                    AnnouncementService announcementService,
                                    IdentityManager identityManager) {
    this.ruleService = ruleService;
    this.announcementService = announcementService;
    this.identityManager = identityManager;
  }

  /**
   * @param toolName the MCP tool name
   * @return true for the deletion of a quest and the cancellation of an
   *         announcement
   */
  @Override
  public boolean supports(String toolName) {
    return toolName != null && TOOLS.contains(toolName);
  }

  /**
   * @param toolName the MCP tool name
   * @return true for the tools this precheck supports
   */
  @Override
  public boolean checksRights(String toolName) {
    return supports(toolName);
  }

  /**
   * @param toolName the MCP tool name
   * @param arguments the call arguments, camel-case keys
   * @param username the user the call runs as
   * @throws IllegalArgumentException with a text written for the assistant when
   *           the user may not make the change, or can't see what it is on
   */
  @Override
  public void check(String toolName, Map<String, Object> arguments, String username) {
    boolean quest = DELETE_QUEST.equals(toolName);
    Long id = McpToolRights.id(arguments, quest ? "questId" : "announcementId");
    if (id == null || id <= 0) {
      // the tool tells what it needs
      return;
    }
    if (quest) {
      checkQuest(id, username);
    } else {
      checkAnnouncement(id, username);
    }
  }

  /**
   * @param questId the quest
   * @param username the user the call runs as
   */
  private void checkQuest(long questId, String username) {
    RuleDTO quest = ruleService.findRuleById(questId);
    if (!ruleService.canViewRule(quest, username)) {
      throw McpToolRights.notFound();
    } else if (!ruleService.canEditRule(quest, username)) {
      throw McpToolRights.notAllowed("delete the quest '%s'".formatted(quest.getTitle()), "An owner of its campaign");
    }
  }

  /**
   * @param announcementId the announcement
   * @param username the user the call runs as
   */
  private void checkAnnouncement(long announcementId, String username) {
    Announcement announcement = announcementService.getAnnouncementById(announcementId);
    if (announcement == null) {
      throw McpToolRights.notFound();
    }
    Identity identity = identityManager.getOrCreateUserIdentity(username);
    if (identity != null && identity.getId().equals(String.valueOf(announcement.getCreator()))) {
      return;
    }
    Long questId = announcement.getChallengeId();
    if (questId == null || questId <= 0 || !ruleService.canViewRule(ruleService.findRuleById(questId), username)) {
      throw McpToolRights.notFound();
    }
    throw McpToolRights.notAllowed("cancel this announcement", "Only the person who made it");
  }

}
