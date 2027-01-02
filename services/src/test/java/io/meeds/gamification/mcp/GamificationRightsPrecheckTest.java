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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;
import org.junit.function.ThrowingRunnable;

import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.manager.IdentityManager;

import io.meeds.gamification.model.Announcement;
import io.meeds.gamification.model.RuleDTO;
import io.meeds.gamification.service.AnnouncementService;
import io.meeds.gamification.service.RuleService;
import io.meeds.mcp.server.util.McpToolRights;

/**
 * The deletion of a quest or the cancellation of an announcement its user has
 * no right to make is refused before they are asked to approve it (EXO-98516).
 */
public class GamificationRightsPrecheckTest {

  private static final String        USER                = "samuel";

  private final RuleService          ruleService         = mock(RuleService.class);

  private final AnnouncementService  announcementService = mock(AnnouncementService.class);

  private final IdentityManager      identityManager     = mock(IdentityManager.class);

  private GamificationRightsPrecheck precheck;

  private RuleDTO                    quest;

  private Announcement               announcement;

  @Before
  public void setUp() {
    precheck = new GamificationRightsPrecheck(ruleService, announcementService, identityManager);
    quest = new RuleDTO();
    quest.setId(5L);
    quest.setTitle("Welcome a colleague");
    announcement = new Announcement();
    announcement.setId(8);
    announcement.setChallengeId(5L);
    announcement.setCreator(31L);
    Identity samuel = new Identity("30");
    when(identityManager.getOrCreateUserIdentity(USER)).thenReturn(samuel);
    when(ruleService.findRuleById(5L)).thenReturn(quest);
    when(announcementService.getAnnouncementById(8L)).thenReturn(announcement);
  }

  /** Mutants: one tool forgotten; another one checked. */
  @Test
  public void checksTheRightsOfTheTwoTools() {
    for (String tool : new String[] { "delete_quest", "cancel_quest_announcement" }) {
      assertTrue(tool, precheck.supports(tool));
      assertTrue(tool, precheck.checksRights(tool));
    }
    assertFalse(precheck.supports("update_quest"));
    assertFalse(precheck.supports(null));
  }

  /** An owner of the campaign may delete its quest. */
  @Test
  public void anOwnerOfTheCampaignMayDeleteAQuest() {
    when(ruleService.canViewRule(quest, USER)).thenReturn(true);
    when(ruleService.canEditRule(quest, USER)).thenReturn(true);
    precheck.check("delete_quest", Map.of("questId", 5), USER);
  }

  /** Who only sees the quest is told who can, by role. */
  @Test
  public void whoOnlySeesTheQuestIsToldWhoCan() {
    when(ruleService.canViewRule(quest, USER)).thenReturn(true);
    String refusal = refusal(() -> precheck.check("delete_quest", Map.of("questId", 5), USER));
    assertTrue(refusal, refusal.contains("delete the quest 'Welcome a colleague'. An owner of its campaign can."));
  }

  /** A quest they can't see reads as none, and its name isn't told. */
  @Test
  public void aQuestTheyCantSeeReadsAsNone() {
    assertEquals(McpToolRights.NOT_FOUND, refusal(() -> precheck.check("delete_quest", Map.of("questId", 5), USER)));
    assertEquals(McpToolRights.NOT_FOUND, refusal(() -> precheck.check("delete_quest", Map.of("questId", 6), USER)));
  }

  /** The author may cancel, even when they no longer see the quest. */
  @Test
  public void theAuthorMayCancelTheirAnnouncement() {
    announcement.setCreator(30L);
    precheck.check("cancel_quest_announcement", Map.of("announcementId", 8), USER);
  }

  /** Nobody else may, an owner of the campaign included. */
  @Test
  public void nobodyElseMayCancelAnAnnouncement() {
    when(ruleService.canViewRule(quest, USER)).thenReturn(true);
    when(ruleService.canEditRule(quest, USER)).thenReturn(true);
    String refusal = refusal(() -> precheck.check("cancel_quest_announcement", Map.of("announcementId", 8), USER));
    assertTrue(refusal, refusal.contains("cancel this announcement. Only the person who made it can."));
  }

  /** An announcement of a quest they can't see reads as none. */
  @Test
  public void anAnnouncementTheyCantSeeReadsAsNone() {
    assertEquals(McpToolRights.NOT_FOUND, refusal(() -> precheck.check("cancel_quest_announcement", Map.of("announcementId", 8), USER)));
    assertEquals(McpToolRights.NOT_FOUND, refusal(() -> precheck.check("cancel_quest_announcement", Map.of("announcementId", 9), USER)));
    announcement.setChallengeId(null);
    assertEquals(McpToolRights.NOT_FOUND, refusal(() -> precheck.check("cancel_quest_announcement", Map.of("announcementId", 8), USER)));
  }

  /** The tools tell what they need themselves. */
  @Test
  public void aCallWithoutAnIdIsLeftToTheTool() {
    for (String tool : new String[] { "delete_quest", "cancel_quest_announcement" }) {
      precheck.check(tool, new HashMap<>(), USER);
      precheck.check(tool, Map.of("questId", 0, "announcementId", 0), USER);
    }
    verifyNoInteractions(ruleService, announcementService);
  }

  /**
   * @param call a refused call
   * @return what the assistant reads
   */
  private static String refusal(ThrowingRunnable call) {
    return assertThrows(IllegalArgumentException.class, call).getMessage();
  }

}
