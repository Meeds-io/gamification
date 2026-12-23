/**
 * This file is part of the Meeds project (https://meeds.io/).
 * Copyright (C) 2022 Meeds Association
 * contact@meeds.io
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301, USA.
 */

package io.meeds.gamification.dao;

import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.jpa.storage.dao.IdentityDAO;
import org.exoplatform.social.core.jpa.storage.entity.IdentityEntity;

import io.meeds.gamification.constant.EntityType;
import io.meeds.gamification.constant.IdentityType;
import io.meeds.gamification.constant.RealizationStatus;
import io.meeds.gamification.entity.ProgramEntity;
import io.meeds.gamification.entity.RealizationEntity;
import io.meeds.gamification.entity.RuleEntity;
import io.meeds.gamification.model.PiechartLeaderboard;
import io.meeds.gamification.model.ProgramDTO;
import io.meeds.gamification.model.StandardLeaderboard;
import io.meeds.gamification.model.filter.RealizationFilter;
import io.meeds.gamification.test.AbstractServiceTest;
import io.meeds.gamification.utils.Utils;

public class RealizationDAOTest extends AbstractServiceTest { // NOSONAR

  @Test
  public void testRealizationsAreNotSortedOnTheTotalOfTheirEarner() {
    RealizationFilter filter = new RealizationFilter();
    filter.setSortField("globalScore");
    assertThrows(IllegalArgumentException.class, () -> realizationDAO.findRealizationsByFilter(filter, 0, 10));

    filter.setSortField("actionScore");
    assertNotNull(realizationDAO.findRealizationsByFilter(filter, 0, 10));
  }

  @Test
  public void testGetLeaderboardRank() {
    assertEquals(0, realizationDAO.getLeaderboardRank(IdentityType.USER, Long.parseLong(TEST_USER_EARNER)));
    ProgramEntity domainEntity1 = newDomain();
    RealizationEntity realizationEntity1 = newRealizationEntity("rule", domainEntity1.getId());
    assertEquals(1, realizationDAO.getLeaderboardRank(IdentityType.USER, Long.parseLong(TEST_USER_EARNER)));

    realizationEntity1.setStatus(RealizationStatus.REJECTED);
    realizationDAO.update(realizationEntity1);
    restartTransaction();
    assertEquals(0, realizationDAO.getLeaderboardRank(IdentityType.USER, Long.parseLong(TEST_USER_EARNER)));

    ProgramEntity domainEntity2 = newDomain();
    newRealizationEntity("rule", domainEntity2.getId());
    assertEquals(1, realizationDAO.getLeaderboardRank(IdentityType.USER, Long.parseLong(TEST_USER_EARNER)));

    assertEquals(1, realizationDAO.getLeaderboardRankByDates(IdentityType.USER, Long.parseLong(TEST_USER_EARNER), fromDate, toDate));
    assertEquals(0, realizationDAO.getLeaderboardRankByDates(IdentityType.USER, Long.parseLong(TEST_USER_EARNER), toDate, toDate));

    assertEquals(1, realizationDAO.getLeaderboardRankByProgramIds(IdentityType.USER, Long.parseLong(TEST_USER_EARNER), domainEntity2.getId()));
    assertEquals(0, realizationDAO.getLeaderboardRankByProgramIds(IdentityType.USER, Long.parseLong(TEST_USER_EARNER), domainEntity1.getId()));

    assertEquals(0,
                 realizationDAO.getLeaderboardRankByDatesAndProgramIds(IdentityType.USER,
                                                                       Long.parseLong(TEST_USER_EARNER),
                                                                       fromDate,
                                                                       toDate,
                                                                       domainEntity1.getId()));
    assertEquals(0,
                 realizationDAO.getLeaderboardRankByDatesAndProgramIds(IdentityType.USER,
                                                                       Long.parseLong(TEST_USER_EARNER),
                                                                       toDate,
                                                                       toDate,
                                                                       domainEntity2.getId()));
    assertEquals(1,
                 realizationDAO.getLeaderboardRankByDatesAndProgramIds(IdentityType.USER,
                                                                       Long.parseLong(TEST_USER_EARNER),
                                                                       fromDate,
                                                                       toDate,
                                                                       domainEntity2.getId()));
    assertEquals(0,
                 realizationDAO.getLeaderboardRankByDatesAndProgramIds(IdentityType.USER,
                                                                       Long.parseLong(TEST_USER_EARNER),
                                                                       toDate,
                                                                       toDate,
                                                                       domainEntity1.getId()));
  }

  @Test
  public void testGetLeaderboard() {
    assertEquals(0, realizationDAO.getLeaderboard(IdentityType.USER, 0, 10).size());
    ProgramEntity domainEntity = newDomain();
    RealizationEntity realizationEntity = newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    List<StandardLeaderboard> leaderboardList = realizationDAO.getLeaderboard(IdentityType.USER, 0, 10);
    assertEquals(1, leaderboardList.size());
    assertEquals(TEST_USER_EARNER, leaderboardList.get(0).getEarnerId());
    assertEquals(Integer.parseInt(TEST_SCORE) * 3L, leaderboardList.get(0).getReputationScore());
    realizationEntity.setStatus(RealizationStatus.REJECTED);
    realizationDAO.update(realizationEntity);
    leaderboardList = realizationDAO.getLeaderboard(IdentityType.USER, 0, 10);
    assertEquals(1, leaderboardList.size());
    assertEquals(TEST_USER_EARNER, leaderboardList.get(0).getEarnerId());
    assertEquals(Integer.parseInt(TEST_SCORE) * 2L, leaderboardList.get(0).getReputationScore());
  }

  @Test
  public void testGetLeaderboardExcludesDeactivatedEarners() {
    ProgramEntity domainEntity = newDomain();
    RuleEntity rule = newRule("rule", domainEntity.getId());
    // an earner backed by a real social identity row (TEST_USER_EARNER has none)
    IdentityDAO identityDAO = ExoContainerContext.getService(IdentityDAO.class);
    IdentityEntity earnerEntity = new IdentityEntity();
    earnerEntity.setProviderId(OrganizationIdentityProvider.NAME);
    earnerEntity.setRemoteId("leaderboardEarner");
    earnerEntity.setEnabled(true);
    earnerEntity.setDeleted(false);
    earnerEntity = identityDAO.create(earnerEntity);
    restartTransaction();
    String earnerId = String.valueOf(earnerEntity.getId());
    try {
      newRealizationByRuleByEarnerId(rule, earnerId);
      List<String> earners = realizationDAO.getLeaderboard(IdentityType.USER, 0, 10)
                                           .stream()
                                           .map(StandardLeaderboard::getEarnerId)
                                           .toList();
      assertTrue(earners.contains(earnerId));
      assertEquals(1, realizationDAO.getLeaderboardRank(IdentityType.USER, earnerEntity.getId()));

      // a deactivated (or deleted) account must leave the leaderboard and its ranking
      earnerEntity = identityDAO.find(earnerEntity.getId());
      earnerEntity.setEnabled(false);
      identityDAO.update(earnerEntity);
      restartTransaction();
      earners = realizationDAO.getLeaderboard(IdentityType.USER, 0, 10)
                              .stream()
                              .map(StandardLeaderboard::getEarnerId)
                              .toList();
      assertFalse(earners.contains(earnerId));
      assertEquals(0, realizationDAO.getLeaderboardRank(IdentityType.USER, earnerEntity.getId()));
    } finally {
      identityDAO.delete(identityDAO.find(earnerEntity.getId()));
      restartTransaction();
    }
  }

  @Test
  public void testFindActionHistoryByActionTitleAndEarnerIdAndReceiverAndObjectId() {
    ProgramEntity domainEntity = newDomain();
    RealizationEntity realizationEntity = newRealizationEntity("rule", domainEntity.getId());
    assertNotNull(realizationDAO.findLastRealizationByRuleIdAndEarnerIdAndReceiverAndObjectId(realizationEntity.getRuleEntity()
                                                                                                                .getId(),
                                                                                               TEST_USER_EARNER,
                                                                                               TEST_USER_EARNER,
                                                                                               "objectId",
                                                                                               "objectType"));
  }

  @Test
  public void testFindAllActionsHistoryByDateByDomain() {
    ProgramEntity domainEntity = newDomain();
    assertEquals(0,
                 realizationDAO.getLeaderboardByDatesAndProgramIds(fromDate,
                                                                  new Date(),
                                                                  IdentityType.USER,
                                                                  0,
                                                                  10,
                                                                  domainEntity.getId())
                               .size());
    RealizationEntity realizationEntity = newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    List<StandardLeaderboard> leaderboardList = realizationDAO.getLeaderboardByDatesAndProgramIds(fromDate,
                                                                                                 new Date(),
                                                                                                 IdentityType.USER,
                                                                                                 0,
                                                                                                 10,
                                                                                                 domainEntity.getId());
    assertEquals(leaderboardList.size(), 1);
    assertEquals(leaderboardList.getFirst().getEarnerId(), TEST_USER_EARNER);
    assertEquals(leaderboardList.getFirst().getReputationScore(), Integer.parseInt(TEST_SCORE) * 3L);
    realizationEntity.setStatus(RealizationStatus.REJECTED);
    realizationDAO.update(realizationEntity);
    leaderboardList = realizationDAO.getLeaderboard(IdentityType.USER, 0, 10);
    assertEquals(leaderboardList.size(), 1);
    assertEquals(leaderboardList.getFirst().getEarnerId(), TEST_USER_EARNER);
    assertEquals(leaderboardList.getFirst().getReputationScore(), Integer.parseInt(TEST_SCORE) * 2L);
  }

  @Test
  public void testFindAllActionsHistoryByDomain() {
    ProgramEntity domainEntity = newDomain();
    assertEquals(0, realizationDAO.getLeaderboardByProgramIds(IdentityType.USER, 0, 10, domainEntity.getId()).size());
    RealizationEntity realizationEntity = newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    List<StandardLeaderboard> leaderboardList = realizationDAO.getLeaderboardByProgramIds(IdentityType.USER,
                                                                                          0,
                                                                                          10,
                                                                                          domainEntity.getId());
    assertEquals(leaderboardList.size(), 1);
    assertEquals(leaderboardList.get(0).getEarnerId(), TEST_USER_EARNER);
    assertEquals(leaderboardList.get(0).getReputationScore(), Integer.parseInt(TEST_SCORE) * 3L);
    realizationEntity.setStatus(RealizationStatus.REJECTED);
    realizationDAO.update(realizationEntity);
    leaderboardList = realizationDAO.getLeaderboard(IdentityType.USER, 0, 10);
    assertEquals(leaderboardList.size(), 1);
    assertEquals(leaderboardList.get(0).getEarnerId(), TEST_USER_EARNER);
    assertEquals(leaderboardList.get(0).getReputationScore(), Integer.parseInt(TEST_SCORE) * 2L);
  }

  @Test
  public void testFindAllActionsHistoryByDate() {
    assertEquals(realizationDAO.getLeaderboardByDates(fromDate, new Date(), IdentityType.USER, 0, 10).size(), 0);
    ProgramEntity domainEntity = newDomain();
    RealizationEntity realizationEntity = newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    List<StandardLeaderboard> leaderboardList = realizationDAO.getLeaderboardByDates(fromDate,
                                                                                     new Date(),
                                                                                     IdentityType.USER,
                                                                                     0,
                                                                                     10);
    assertEquals(1, leaderboardList.size());
    assertEquals(TEST_USER_EARNER, leaderboardList.getFirst().getEarnerId());
    assertEquals(Integer.parseInt(TEST_SCORE) * 3L, leaderboardList.getFirst().getReputationScore());
    realizationEntity.setStatus(RealizationStatus.REJECTED);
    realizationDAO.update(realizationEntity);
    leaderboardList = realizationDAO.getLeaderboardByDates(fromDate, new Date(), IdentityType.USER, 0, 10);
    assertEquals(1, leaderboardList.size());
    assertEquals(TEST_USER_EARNER, leaderboardList.getFirst().getEarnerId());
    assertEquals(Integer.parseInt(TEST_SCORE) * 2, leaderboardList.getFirst().getReputationScore());
  }

  /**
   * The announcements-only predicate must be executed by the engine and applied
   * BEFORE pagination: the tool that lists a user's announcements used to filter
   * the page it received, so a page full of automatic point awards answered
   * "you have no announcement".
   */
  @Test
  public void testFindRealizationsByFilterAnnouncementsOnly() {
    ProgramEntity domainEntity = newDomain();
    RealizationEntity automaticAward = newRealizationEntity("automatic-rule", domainEntity.getId());
    RealizationEntity announcement = newRealizationEntity("manual-rule", domainEntity.getId(), true);
    // AnnouncementStorage is the only writer of the creator column, which is
    // what makes a realization an announcement.
    announcement.setCreator(TEST_USER_EARNER_LONG);
    realizationDAO.update(announcement);
    restartTransaction();

    RealizationFilter filter = new RealizationFilter();
    filter.setEarnerIds(Collections.singletonList(TEST_USER_EARNER));
    filter.setEarnerType(IdentityType.USER);

    // Ascending by id, so the automatic award is the first row of the page.
    List<Long> firstPage = realizationDAO.findRealizationsByFilter(filter, 0, 1);
    assertEquals(Collections.singletonList(automaticAward.getId()), firstPage);
    assertEquals(2, realizationDAO.countRealizationsByFilter(filter));

    filter.setAnnouncementsOnly(true);
    assertEquals(Collections.singletonList(announcement.getId()),
                 realizationDAO.findRealizationsByFilter(filter, 0, 1));
    assertEquals(1, realizationDAO.countRealizationsByFilter(filter));
  }

  @Test
  public void testFindAllActionsHistory() {
    assertEquals(realizationDAO.getLeaderboard(IdentityType.USER, 0, LIMIT).size(), 0);
    ProgramEntity domainEntity = newDomain();
    RealizationEntity realizationEntity = newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    List<StandardLeaderboard> leaderboardList = realizationDAO.getLeaderboard(IdentityType.USER, 0, LIMIT);
    assertEquals(1, leaderboardList.size());
    assertEquals(TEST_USER_EARNER, leaderboardList.getFirst().getEarnerId());
    assertEquals(Integer.parseInt(TEST_SCORE) * 3L, leaderboardList.getFirst().getReputationScore());
    realizationEntity.setStatus(RealizationStatus.REJECTED);
    realizationDAO.update(realizationEntity);
    leaderboardList = realizationDAO.getLeaderboardByDates(fromDate, new Date(), IdentityType.USER, 0, 10);
    assertEquals(1, leaderboardList.size());
    assertEquals(TEST_USER_EARNER, leaderboardList.getFirst().getEarnerId());
    assertEquals(Integer.parseInt(TEST_SCORE) * 2L, leaderboardList.getFirst().getReputationScore());
  }

  @Test
  public void testFindActionsHistoryByDateByDomain() {
    ProgramEntity domainEntity = newDomain();
    assertEquals(realizationDAO.getLeaderboardByDatesAndProgramIds(fromDate,
                                                                  new Date(),
                                                                  IdentityType.USER,
                                                                  0,
                                                                  LIMIT,
                                                                  domainEntity.getId())
                               .size(),
                 0);
    newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    List<StandardLeaderboard> leaderboardList = realizationDAO.getLeaderboardByDatesAndProgramIds(fromDate,
                                                                                                  new Date(),
                                                                                                  IdentityType.USER,
                                                                                                  0,
                                                                                                  LIMIT,
                                                                                                  domainEntity.getId());
    assertEquals(leaderboardList.size(), 1);
    assertEquals(leaderboardList.getFirst().getEarnerId(), TEST_USER_EARNER);
    assertEquals(leaderboardList.getFirst().getReputationScore(), Integer.parseInt(TEST_SCORE) * 3L);
  }

  @Test
  public void testFindStatsByUserId() {
    assertEquals(realizationDAO.getLeaderboardStatsByIdentityIdAndDates(TEST_USER_EARNER, null, fromDate, toDate).size(), 0);
    ProgramEntity domainEntity = newDomain();
    newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    List<PiechartLeaderboard> pieChartLeaderboardList = realizationDAO.getLeaderboardStatsByIdentityIdAndDates(TEST_USER_EARNER,
                                                                                                               null,
                                                                                                               fromDate,
                                                                                                               toDate);
    assertEquals(pieChartLeaderboardList.size(), 1);
    PiechartLeaderboard piechartLeaderboard = pieChartLeaderboardList.get(0);
    ProgramDTO program = programService.getProgramById(piechartLeaderboard.getProgramId());
    assertNotNull(program);
    assertEquals(GAMIFICATION_DOMAIN, program.getTitle());
  }

  @Test
  public void testFindStatsByUserIdWhenProgramDeleted() {
    assertTrue(realizationDAO.getLeaderboardStatsByIdentityIdAndDates(TEST_USER_EARNER,
                                                                      null,
                                                                      fromDate,
                                                                      toDate)
                             .isEmpty());
    ProgramEntity domainEntity = newDomain();
    RuleEntity rule = newRule("rule", domainEntity.getId());
    RealizationEntity realization1 = newRealizationByRuleByEarnerId(rule, TEST_USER_EARNER);
    RealizationEntity realization2 = newRealizationByRuleByEarnerId(rule, TEST_USER_EARNER);
    RealizationEntity realization3 = newRealizationByRuleByEarnerId(rule, TEST_USER_EARNER);
    assertEquals(1,
                 realizationDAO.getLeaderboardStatsByIdentityIdAndDates(TEST_USER_EARNER,
                                                                        null,
                                                                        fromDate,
                                                                        toDate)
                               .size());
    realization1.setDomainEntity(null);
    realizationDAO.update(realization1);
    realization2.setDomainEntity(null);
    realizationDAO.update(realization2);
    realization3.setDomainEntity(null);
    realizationDAO.update(realization3);
    assertTrue(realizationDAO.getLeaderboardStatsByIdentityIdAndDates(TEST_USER_EARNER,
                                                                      null,
                                                                      fromDate,
                                                                      toDate)
                             .isEmpty());
  }

  @Test
  public void testFindDomainScoreByIdentityId() {
    ProgramEntity domainEntity = newDomain();
    assertEquals(realizationDAO.getScorePerProgramByIdentityId(TEST_USER_EARNER).size(), 0);
    newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    assertEquals(1, realizationDAO.getScorePerProgramByIdentityId(TEST_USER_EARNER).size());
    assertEquals(Integer.parseInt(TEST_SCORE) * 3L,
                 realizationDAO.getScorePerProgramByIdentityId(TEST_USER_EARNER).get(0).getScore());
  }

  @Test
  public void testFindUserReputationScoreBetweenDate() {
    assertEquals(realizationDAO.getScoreByIdentityIdAndBetweenDates(TEST_USER_EARNER, fromDate, toDate), 0);
    ProgramEntity domainEntity = newDomain();
    RealizationEntity realizationEntity = newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    assertEquals(Integer.parseInt(TEST_SCORE) * 3L,
                 realizationDAO.getScoreByIdentityIdAndBetweenDates(TEST_USER_EARNER, fromDate, toDate));
    realizationEntity.setStatus(RealizationStatus.REJECTED);
    realizationDAO.update(realizationEntity);
    assertEquals(Integer.parseInt(TEST_SCORE) * 2L,
                 realizationDAO.getScoreByIdentityIdAndBetweenDates(TEST_USER_EARNER, fromDate, toDate));
  }

  @Test
  public void testFindUsersReputationScoreBetweenDate() {

    List<String> earnersId = new ArrayList<>();
    earnersId.add(TEST_USER_EARNER);
    Map<Long, Long> scores = realizationDAO.getScoreByIdentityIdsAndBetweenDates(earnersId, fromDate, toDate);
    assertEquals(Long.valueOf(0), java.util.Optional.ofNullable(scores.get(Long.parseLong(TEST_USER_EARNER))).orElse(0L));
    ProgramEntity domainEntity = newDomain();
    RealizationEntity realizationEntity = newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());
    newRealizationEntity("rule", domainEntity.getId());

    scores = realizationDAO.getScoreByIdentityIdsAndBetweenDates(earnersId, fromDate, toDate);
    Long expected = Integer.parseInt(TEST_SCORE) * 3L;
    assertEquals(expected, java.util.Optional.ofNullable(scores.get(Long.parseLong(TEST_USER_EARNER))).orElse(0L));

    realizationEntity.setStatus(RealizationStatus.REJECTED);
    realizationDAO.update(realizationEntity);
    expected = Integer.parseInt(TEST_SCORE) * 2L;
    scores = realizationDAO.getScoreByIdentityIdsAndBetweenDates(earnersId, fromDate, toDate);
    assertEquals(expected, java.util.Optional.ofNullable(scores.get(Long.parseLong(TEST_USER_EARNER))).orElse(0L));
  }

  @Test
  public void testFindAllRealizationsByFilterSortByActionType() {
    RuleEntity rule1Automatic = newRule("testFindRealizationsByFilterSortByActionType1", "domain1", true, EntityType.AUTOMATIC);
    RuleEntity rule2Automatic = newRule("testFindRealizationsByFilterSortByActionType2", "domain2", true, EntityType.AUTOMATIC);
    RuleEntity rule3Manual = newRule("testFindRealizationsByFilterSortByActionType3", "domain3", true, EntityType.MANUAL);

    List<RealizationEntity> histories = new ArrayList<>();
    histories.add(newRealizationEntityWithRuleId(rule1Automatic.getEventEntity().getTitle(), rule1Automatic.getId()));
    histories.add(newRealizationEntityWithRuleId("", rule3Manual.getId()));
    histories.add(newRealizationEntityWithRuleId("", rule1Automatic.getId()));
    histories.add(newRealizationEntityWithRuleId(rule3Manual.getEventEntity().getTitle(), rule3Manual.getId()));
    histories.add(newRealizationEntityWithRuleId("", rule2Automatic.getId()));
    histories.add(newRealizationEntityWithRuleId(rule2Automatic.getEventEntity().getTitle(), rule2Automatic.getId()));
    histories.add(newRealizationEntityWithRuleId("", rule3Manual.getId()));

    RealizationFilter dateFilter = new RealizationFilter();
    List<Long> domainIds = Collections.emptyList();
    dateFilter.setFromDate(fromDate);
    dateFilter.setToDate(toDate);
    dateFilter.setSortField("type");
    dateFilter.setSortDescending(true);
    dateFilter.setEarnerIds(new ArrayList<>());
    dateFilter.setEarnerType(IdentityType.getType(""));
    dateFilter.setProgramIds(domainIds);
    List<Long> ids = realizationDAO.findRealizationsByFilter(dateFilter, 0, 2);
    assertNotNull(ids);
    assertEquals(2, ids.size());
    assertEquals(Arrays.asList(histories.get(6).getId(), histories.get(3).getId()),
                 ids);

    ids = realizationDAO.findRealizationsByFilter(dateFilter, 0, 4);
    assertNotNull(ids);
    assertEquals(4, ids.size());
    assertEquals(Arrays.asList(histories.get(6).getId(),
                               histories.get(3).getId(),
                               histories.get(1).getId(),
                               histories.get(5).getId()),
                 ids);

    dateFilter.setSortDescending(false);
    ids = realizationDAO.findRealizationsByFilter(dateFilter, 0, 2);
    assertNotNull(ids);
    assertEquals(2, ids.size());
    assertEquals(Arrays.asList(histories.get(5).getId(), histories.get(4).getId()),
                 ids);

    ids = realizationDAO.findRealizationsByFilter(dateFilter, 2, 6);
    assertNotNull(ids);
    assertEquals(5, ids.size());
    assertEquals(Arrays.asList(histories.get(2).getId(),
                               histories.get(0).getId(),
                               histories.get(6).getId(),
                               histories.get(3).getId(),
                               histories.get(1).getId()),
                 ids);
  }

  @Test
  public void testFindAllRealizationsByFilter() {
    // testing findRealizationsByFilter when only dates given
    RealizationFilter dateFilter = new RealizationFilter();
    List<Long> domainIds = Collections.emptyList();
    dateFilter.setFromDate(fromDate);
    dateFilter.setToDate(toDate);
    dateFilter.setSortField("date");
    dateFilter.setEarnerIds(new ArrayList<>());
    dateFilter.setEarnerType(IdentityType.getType(""));
    dateFilter.setProgramIds(domainIds);
    // Test default Sort field = 'date' with sort descending = false
    List<Long> filteredRealizations = realizationDAO.findRealizationsByFilter(dateFilter,
                                                                              OFFSET,
                                                                              LIMIT);
    assertEquals(0, filteredRealizations.size());

    List<RealizationEntity> createdActionHistories = new ArrayList<>();
    ProgramEntity domainEntity = newDomain();
    long domainId = domainEntity.getId();
    for (int i = 0; i < LIMIT * 2; i++) {
      createdActionHistories.add(newRealizationEntity("rule", domainId));
    }

    filteredRealizations = realizationDAO.findRealizationsByFilter(dateFilter, OFFSET, LIMIT);
    assertEquals(LIMIT, filteredRealizations.size());
    assertEquals(createdActionHistories.subList(0, LIMIT)
                                       .stream()
                                       .map(RealizationEntity::getId)
                                       .toList(),
                 filteredRealizations);

    // Test explicit Sort field = 'date' with sort descending = false
    dateFilter.setSortField("date");
    dateFilter.setSortDescending(false);
    filteredRealizations = realizationDAO.findRealizationsByFilter(dateFilter, OFFSET, LIMIT);
    assertEquals(LIMIT, filteredRealizations.size());
    assertEquals(createdActionHistories.subList(0, 3)
                                       .stream()
                                       .map(RealizationEntity::getId)
                                       .toList(),
                 filteredRealizations);

    // Test explicit Sort field = 'date' with sort descending = true
    dateFilter.setSortField("date");
    dateFilter.setSortDescending(true);

    filteredRealizations = realizationDAO.findRealizationsByFilter(dateFilter, OFFSET, LIMIT);
    Collections.reverse(createdActionHistories);
    assertEquals(createdActionHistories.subList(0, 3)
                                       .stream()
                                       .map(RealizationEntity::getId)
                                       .toList(),
                 filteredRealizations);
  }

  @Test
  public void testFindRealizationsByFilterSortByActionTypeInDateRange() {
    RuleEntity rule1Automatic = newRule("testFindRealizationsByFilterSortByActionType1", "domain1", true, EntityType.AUTOMATIC);
    RuleEntity rule2Automatic = newRule("testFindRealizationsByFilterSortByActionType2", "domain2", true, EntityType.AUTOMATIC);
    RuleEntity rule3Manual = newRule("testFindRealizationsByFilterSortByActionType3", "domain3", true, EntityType.MANUAL);

    List<RealizationEntity> histories = new ArrayList<>();
    histories.add(newRealizationToBeSortedByActionTypeInDateRange(fromDate,
                                                                  rule1Automatic.getEventEntity().getTitle(),
                                                                  rule1Automatic.getId()));
    histories.add(newRealizationToBeSortedByActionTypeInDateRange(fromDate, "", rule3Manual.getId()));
    histories.add(newRealizationToBeSortedByActionTypeInDateRange(fromDate, "", rule1Automatic.getId()));
    histories.add(newRealizationToBeSortedByActionTypeInDateRange(fromDate,
                                                                  rule3Manual.getEventEntity().getTitle(),
                                                                  rule3Manual.getId()));
    histories.add(newRealizationToBeSortedByActionTypeInDateRange(fromDate, "", rule2Automatic.getId()));
    histories.add(newRealizationToBeSortedByActionTypeInDateRange(fromDate,
                                                                  rule2Automatic.getEventEntity().getTitle(),
                                                                  rule2Automatic.getId()));
    histories.add(newRealizationToBeSortedByActionTypeInDateRange(outOfRangeDate,
                                                                  rule3Manual.getEventEntity().getTitle(),
                                                                  rule3Manual.getId()));

    RealizationFilter dateFilter = new RealizationFilter();
    List<Long> domainIds = Collections.emptyList();
    dateFilter.setProgramIds(domainIds);
    dateFilter.setFromDate(fromDate);
    dateFilter.setToDate(toDate);
    dateFilter.setSortField("type");
    dateFilter.setSortDescending(true);
    dateFilter.setEarnerIds(new ArrayList<>());
    dateFilter.setEarnerType(IdentityType.getType(""));
    List<Long> ids = realizationDAO.findRealizationsByFilter(dateFilter, 0, 2);
    assertNotNull(ids);
    assertEquals(2, ids.size());
    assertEquals(Arrays.asList(histories.get(3).getId(), histories.get(1).getId()),
                 ids);
    assertTrue(ids.stream()
                  .map(realizationDAO::find)
                  .map(RealizationEntity::getCreatedDate)
                  .map(this::isThisDateWithinThisRange)
                  .reduce(true, Boolean::logicalAnd));

    ids = realizationDAO.findRealizationsByFilter(dateFilter, 0, 3);
    assertNotNull(ids);
    assertEquals(3, ids.size());
    assertEquals(Arrays.asList(histories.get(3).getId(), histories.get(1).getId(), histories.get(5).getId()),
                 ids);
    assertTrue(ids.stream()
                  .map(realizationDAO::find)
                  .map(RealizationEntity::getCreatedDate)
                  .map(this::isThisDateWithinThisRange)
                  .reduce(true, Boolean::logicalAnd));

    dateFilter.setSortDescending(false);
    ids = realizationDAO.findRealizationsByFilter(dateFilter, 0, 2);
    assertNotNull(ids);
    assertEquals(2, ids.size());
    assertEquals(Arrays.asList(histories.get(5).getId(), histories.get(4).getId()),
                 ids);
    assertTrue(ids.stream()
                  .map(realizationDAO::find)
                  .map(RealizationEntity::getCreatedDate)
                  .map(this::isThisDateWithinThisRange)
                  .reduce(true, Boolean::logicalAnd));

    ids = realizationDAO.findRealizationsByFilter(dateFilter, 2, 6);
    assertNotNull(ids);
    assertEquals(4, ids.size());
    assertEquals(Arrays.asList(histories.get(2).getId(),
                               histories.get(0).getId(),
                               histories.get(3).getId(),
                               histories.get(1).getId()),
                 ids);
    assertTrue(ids.stream()
                  .map(realizationDAO::find)
                  .map(RealizationEntity::getCreatedDate)
                  .map(this::isThisDateWithinThisRange)
                  .reduce(true, Boolean::logicalAnd));
  }

  @Test
  public void testFindAllRealizationsByFilterSortByStatus() {
    List<RealizationEntity> histories = new ArrayList<>();
    histories.add(newRealizationsByStatus(RealizationStatus.ACCEPTED));
    histories.add(newRealizationsByStatus(RealizationStatus.REJECTED));
    histories.add(newRealizationsByStatus(RealizationStatus.ACCEPTED));

    RealizationFilter dateFilter = new RealizationFilter();
    List<Long> domainIds = Collections.emptyList();
    dateFilter.setProgramIds(domainIds);
    dateFilter.setFromDate(fromDate);
    dateFilter.setToDate(toDate);
    dateFilter.setSortField("status");
    dateFilter.setSortDescending(true);
    dateFilter.setEarnerIds(new ArrayList<>());
    dateFilter.setEarnerType(IdentityType.getType(""));
    List<Long> ids = realizationDAO.findRealizationsByFilter(dateFilter, 0, 2);
    assertNotNull(ids);
    assertEquals(2, ids.size());
    assertEquals(Arrays.asList(histories.get(1).getId(), histories.get(2).getId()),
                 ids);

    ids = realizationDAO.findRealizationsByFilter(dateFilter, 0, 3);
    assertNotNull(ids);
    assertEquals(3, ids.size());
    assertEquals(Arrays.asList(histories.get(1).getId(),
                               histories.get(2).getId(),
                               histories.get(0).getId()),
                 ids);

    dateFilter.setSortDescending(false);
    ids = realizationDAO.findRealizationsByFilter(dateFilter, 0, 2);
    assertNotNull(ids);
    assertEquals(2, ids.size());
    assertEquals(Arrays.asList(histories.get(2).getId(), histories.get(0).getId()),
                 ids);

    ids = realizationDAO.findRealizationsByFilter(dateFilter, 0, 3);
    assertNotNull(ids);
    assertEquals(3, ids.size());
    assertEquals(Arrays.asList(histories.get(2).getId(),
                               histories.get(0).getId(),
                               histories.get(1).getId()),
                 ids);
  }

  @Test
  public void testFindUsersRealizationsByConnectedUserType() {
    // Test get All Realizations when Admin calls, Sort field = 'actionType'
    // with sort descending = true
    List<RealizationEntity> histories = new ArrayList<>();
    histories.add(newRealizationsByEarnerId("1"));
    histories.add(newRealizationsByEarnerId("1"));
    histories.add(newRealizationsByEarnerId("1"));
    histories.add(newRealizationsByEarnerId("1"));
    histories.add(newRealizationsByEarnerId("1"));
    histories.add(newRealizationsByEarnerId("1"));
    histories.add(newRealizationsByEarnerId("2"));

    RealizationFilter dateFilter = new RealizationFilter();

    List<Long> domainIds = Collections.emptyList();
    dateFilter.setProgramIds(domainIds);
    dateFilter.setEarnerIds(new ArrayList<>(Collections.singleton("1")));
    dateFilter.setFromDate(fromDate);
    dateFilter.setToDate(toDate);
    dateFilter.setSortField("type");
    dateFilter.setSortDescending(true);
    dateFilter.setEarnerType(IdentityType.getType(""));

    List<Long> result1 = realizationDAO.findRealizationsByFilter(dateFilter, 0, 6);
    assertNotNull(result1);
    assertEquals(6, result1.size());

    // Test get All Realizations when a simple user calls, Sort field =
    // 'actionType' with sort descending = false
    dateFilter.setEarnerIds(new ArrayList<>(Collections.singleton("2")));
    List<Long> result3 = realizationDAO.findRealizationsByFilter(dateFilter, 0, 6);
    assertNotNull(result3);
    assertEquals(1, result3.size());

    // Test get All Realizations when a simple user calls, Sort field =
    // 'actionType' with sort descending = true
    dateFilter.setSortDescending(true);
    List<Long> result4 = realizationDAO.findRealizationsByFilter(dateFilter, 0, 6);
    assertNotNull(result4);
    assertEquals(1, result4.size());

    // Test get All Realizations when a simple user calls, Sort field = 'date'
    // with sort descending = false
    dateFilter.setSortField("date");
    dateFilter.setSortDescending(false);
    dateFilter.setEarnerIds(new ArrayList<>(Collections.singleton("2")));
    List<Long> result7 = realizationDAO.findRealizationsByFilter(dateFilter, 0, 6);
    assertNotNull(result7);
    assertEquals(1, result7.size());

    // Test get All Realizations when a simple user calls, Sort field = 'date'
    // with sort descending = true
    dateFilter.setSortField("date");
    dateFilter.setSortDescending(true);
    List<Long> result8 = realizationDAO.findRealizationsByFilter(dateFilter, 0, 6);
    assertNotNull(result8);
    assertEquals(1, result8.size());

    // Test get All Realizations when a simple user calls, Sort field = 'status'
    // with sort descending = false
    dateFilter.setSortField("status");
    dateFilter.setSortDescending(false);
    dateFilter.setEarnerIds(new ArrayList<>(Collections.singleton("2")));
    List<Long> result9 = realizationDAO.findRealizationsByFilter(dateFilter, 0, 6);
    assertNotNull(result9);
    assertEquals(1, result9.size());

    // Test get All Realizations when a simple user calls, Sort field = 'status'
    // with sort descending = true
    dateFilter.setSortField("status");
    dateFilter.setSortDescending(true);
    List<Long> result10 = realizationDAO.findRealizationsByFilter(dateFilter, 0, 6);
    assertNotNull(result10);
    assertEquals(1, result10.size());
  }

  @Test
  public void testFindAllRealizationsByDomainId() {

    Date createDate = new Date(System.currentTimeMillis());
    Date lastModifiedDate = new Date(System.currentTimeMillis() + 10);
    ProgramDTO domain1 = new ProgramDTO();
    domain1.setTitle("domain1");
    domain1.setDescription("Description");
    domain1.setCreatedBy(TEST_USER_EARNER);
    domain1.setCreatedDate(Utils.toRFC3339Date(createDate));
    domain1.setLastModifiedBy(TEST_USER_EARNER);
    domain1.setDeleted(false);
    domain1.setEnabled(true);
    domain1.setLastModifiedDate(Utils.toRFC3339Date(lastModifiedDate));
    programService.createProgram(domain1);
    ProgramDTO domain2 = new ProgramDTO();
    domain2.setTitle("domain2");
    domain2.setDescription("Description");
    domain2.setCreatedBy(TEST_USER_EARNER);
    domain2.setCreatedDate(Utils.toRFC3339Date(createDate));
    domain2.setLastModifiedBy(TEST_USER_EARNER);
    domain2.setDeleted(false);
    domain2.setEnabled(true);
    domain2.setLastModifiedDate(Utils.toRFC3339Date(lastModifiedDate));
    programService.createProgram(domain2);

    RuleEntity rule1Automatic = newRule("domain1", "domain1", true, EntityType.AUTOMATIC);
    RuleEntity rule2Automatic = newRule("domain2", "domain2", true, EntityType.AUTOMATIC);
    RuleEntity rule3Manual = newRule("domain2", "domain2", true, EntityType.MANUAL);

    List<RealizationEntity> histories = new ArrayList<>();

    histories.add(newRealizationByRuleByEarnerId(rule1Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule1Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule1Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule2Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule2Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule2Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule3Manual, "1"));

    RealizationFilter dateFilter = new RealizationFilter();
    List<Long> domainIds = new ArrayList<Long>();
    domainIds.add(rule1Automatic.getDomainEntity().getId());
    dateFilter.setProgramIds(domainIds);
    dateFilter.setEarnerIds(new ArrayList<>());
    dateFilter.setFromDate(fromDate);
    dateFilter.setToDate(toDate);
    dateFilter.setEarnerType(IdentityType.getType(""));
    List<Long> result = realizationDAO.findRealizationsByFilter(dateFilter, 0, 6);
    assertNotNull(result);
    assertEquals(3, result.size());
    assertEquals(Arrays.asList(histories.get(0).getId(),
                               histories.get(1).getId(),
                               histories.get(2).getId()),
                 result);
  }

  @Test
  public void testFindAllRealizationsByDomainIdByActionType() {

    Date createDate = new Date(System.currentTimeMillis());
    Date lastModifiedDate = new Date(System.currentTimeMillis() + 10);
    ProgramDTO domain1 = new ProgramDTO();
    domain1.setTitle("domain1");
    domain1.setDescription("Description");
    domain1.setCreatedBy(TEST_USER_EARNER);
    domain1.setCreatedDate(Utils.toRFC3339Date(createDate));
    domain1.setLastModifiedBy(TEST_USER_EARNER);
    domain1.setDeleted(false);
    domain1.setEnabled(true);
    domain1.setLastModifiedDate(Utils.toRFC3339Date(lastModifiedDate));
    programService.createProgram(domain1);
    ProgramDTO domain2 = new ProgramDTO();
    domain2.setTitle("domain2");
    domain2.setDescription("Description");
    domain2.setCreatedBy(TEST_USER_EARNER);
    domain2.setCreatedDate(Utils.toRFC3339Date(createDate));
    domain2.setLastModifiedBy(TEST_USER_EARNER);
    domain2.setDeleted(false);
    domain2.setEnabled(true);
    domain2.setLastModifiedDate(Utils.toRFC3339Date(lastModifiedDate));
    programService.createProgram(domain2);

    RuleEntity rule1Automatic = newRule("domain1", "domain1", true, EntityType.MANUAL);
    RuleEntity rule2Automatic = newRule("domain2", "domain2", true, EntityType.AUTOMATIC);
    RuleEntity rule3Manual = newRule("domain2", "domain1", true, EntityType.MANUAL);

    List<RealizationEntity> histories = new ArrayList<>();

    histories.add(newRealizationByRuleByEarnerId(rule1Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule1Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule1Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule2Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule2Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule2Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule3Manual, "1"));

    RealizationFilter dateFilter = new RealizationFilter();
    List<Long> domainIds = new ArrayList<Long>();
    domainIds.add(rule1Automatic.getDomainEntity().getId());
    dateFilter.setProgramIds(domainIds);
    dateFilter.setEarnerIds(new ArrayList<>());
    dateFilter.setFromDate(fromDate);
    dateFilter.setToDate(toDate);
    dateFilter.setEarnerType(IdentityType.getType(""));
    dateFilter.setSortField("type");
    dateFilter.setSortDescending(true);
    List<Long> result = realizationDAO.findRealizationsByFilter(dateFilter, 0, 6);
    assertNotNull(result);
    assertEquals(3, result.size());
    assertEquals(Arrays.asList(histories.get(2).getId(),
                               histories.get(1).getId(),
                               histories.get(0).getId()),
                 result);
  }

  @Test
  public void testFindAllRealizationsByDomainIdByEarnerId() {

    Date createDate = new Date(System.currentTimeMillis());
    Date lastModifiedDate = new Date(System.currentTimeMillis() + 10);
    ProgramDTO domain1 = new ProgramDTO();
    domain1.setTitle("domain1");
    domain1.setDescription("Description");
    domain1.setCreatedBy(TEST_USER_EARNER);
    domain1.setCreatedDate(Utils.toRFC3339Date(createDate));
    domain1.setLastModifiedBy(TEST_USER_EARNER);
    domain1.setDeleted(false);
    domain1.setEnabled(true);
    domain1.setLastModifiedDate(Utils.toRFC3339Date(lastModifiedDate));
    programService.createProgram(domain1);
    ProgramDTO domain2 = new ProgramDTO();
    domain2.setTitle("domain2");
    domain2.setDescription("Description");
    domain2.setCreatedBy(TEST_USER_EARNER);
    domain2.setCreatedDate(Utils.toRFC3339Date(createDate));
    domain2.setLastModifiedBy(TEST_USER_EARNER);
    domain2.setDeleted(false);
    domain2.setEnabled(true);
    domain2.setLastModifiedDate(Utils.toRFC3339Date(lastModifiedDate));
    programService.createProgram(domain2);

    RuleEntity rule1Automatic = newRule("domain1", "domain1", true, EntityType.AUTOMATIC);
    RuleEntity rule2Automatic = newRule("domain2", "domain2", true, EntityType.AUTOMATIC);
    RuleEntity rule3Manual = newRule("domain2", "domain2", true, EntityType.MANUAL);

    List<RealizationEntity> histories = new ArrayList<>();

    histories.add(newRealizationByRuleByEarnerId(rule1Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule1Automatic, "2"));
    histories.add(newRealizationByRuleByEarnerId(rule1Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule2Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule2Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule2Automatic, "1"));
    histories.add(newRealizationByRuleByEarnerId(rule3Manual, "1"));

    RealizationFilter dateFilter = new RealizationFilter();
    List<Long> domainIds = new ArrayList<Long>();
    domainIds.add(rule1Automatic.getDomainEntity().getId());
    dateFilter.setProgramIds(domainIds);
    dateFilter.setEarnerIds(new ArrayList<>(Collections.singleton("1")));
    dateFilter.setFromDate(fromDate);
    dateFilter.setToDate(toDate);
    dateFilter.setEarnerType(IdentityType.getType(""));
    List<Long> result = realizationDAO.findRealizationsByFilter(dateFilter, 0, 6);
    assertNotNull(result);
    assertEquals(2, result.size());
    assertEquals(Arrays.asList(histories.get(0).getId(),
                               histories.get(2).getId()),
                 result);
  }

}
