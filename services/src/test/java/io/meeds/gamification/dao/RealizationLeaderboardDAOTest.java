/*
 * This file is part of the Meeds project (https://meeds.io/).
 * Copyright (C) 2026 Meeds Association
 * contact@meeds.io
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 */
package io.meeds.gamification.dao;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.Test;

import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.identity.provider.SpaceIdentityProvider;
import org.exoplatform.social.core.jpa.storage.dao.IdentityDAO;
import org.exoplatform.social.core.jpa.storage.entity.IdentityEntity;

import io.meeds.gamification.constant.EntityType;
import io.meeds.gamification.constant.IdentityType;
import io.meeds.gamification.constant.RealizationStatus;
import io.meeds.gamification.entity.ProgramEntity;
import io.meeds.gamification.entity.RealizationEntity;
import io.meeds.gamification.entity.RuleEntity;
import io.meeds.gamification.model.StandardLeaderboard;
import io.meeds.gamification.storage.RealizationStorage;
import io.meeds.gamification.test.AbstractServiceTest;

import jakarta.persistence.Query;

/**
 * Runs each leaderboard and rank query against the query it replaces, on one
 * data set holding tied, disabled, deleted and identity-less earners, spaces,
 * and contributions on both sides of the period borders. The rank of a tied
 * earner, which had no order, is compared with their place in the list.
 */
public class RealizationLeaderboardDAOTest extends AbstractServiceTest { // NOSONAR

  private static final long           ORPHAN_EARNER_ID = 987654L;

  private static final long           DAY              = 86400000L;

  private final List<IdentityEntity>  identities       = new ArrayList<>();

  private Date                        from;

  private Date                        to;

  private ProgramEntity               programA;

  private ProgramEntity               programB;

  private RuleEntity                  ruleA;

  private RuleEntity                  ruleB;

  private long                        tied1;

  private long                        tied2;

  private long                        tied3;

  private long                        borders;

  private long                        other;

  private long                        disabled;

  private long                        deleted;

  private long                        disabledBehind;

  private long                        noPoints;

  private long                        rejectedOnly;

  private long                        zeroScore;

  private long                        space1;

  private long                        space2;

  private long                        disabledSpace;

  @Override
  public void tearDown() {
    try {
      restartTransaction();
      IdentityDAO identityDAO = ExoContainerContext.getService(IdentityDAO.class);
      identities.forEach(identity -> identityDAO.delete(identityDAO.find(identity.getId())));
      identities.clear();
      restartTransaction();
    } finally {
      super.tearDown();
    }
  }

  @Test
  public void testLeaderboardsAndRanksMatchTheFormerQueries() {
    createData();

    for (IdentityType type : IdentityType.values()) {
      assertLeaderboard(type, null, null);
      assertLeaderboard(type, from, null);
      assertLeaderboard(type, null, new Long[] { programA.getId() });
      assertLeaderboard(type, from, new Long[] { programA.getId() });
      assertLeaderboard(type, null, new Long[] { programA.getId(), programB.getId() });
      assertLeaderboard(type, from, new Long[] { programA.getId(), programB.getId() });
    }
  }

  @Test
  public void testRankFollowsTheListOnTies() {
    createData();

    List<Long> tied = ids(uncachedStorage().getLeaderboardByDates(from, to, IdentityType.USER, 0, 100, 0)).stream()
                                                                                                 .filter(List.of(tied1, tied2, tied3)::contains)
                                                                                                 .toList();
    assertEquals(3, tied.size());
    int first = uncachedStorage().getLeaderboardRankByDates(IdentityType.USER, tied.get(0), from, to);
    assertEquals(first + 1, uncachedStorage().getLeaderboardRankByDates(IdentityType.USER, tied.get(1), from, to));
    assertEquals(first + 2, uncachedStorage().getLeaderboardRankByDates(IdentityType.USER, tied.get(2), from, to));
  }

  @Test
  public void testOnlyListedEarnersHaveARank() {
    createData();

    List<Long> users = ids(uncachedStorage().getLeaderboard(IdentityType.USER, 0, 100, 0));
    assertTrue(users.contains(ORPHAN_EARNER_ID));
    assertTrue(users.contains(zeroScore));
    for (long excluded : new long[] { disabled, deleted, disabledBehind, noPoints, rejectedOnly, space1 }) {
      assertFalse(users.contains(excluded));
      assertEquals(0, uncachedStorage().getLeaderboardRank(IdentityType.USER, excluded));
    }
    List<Long> spaces = ids(uncachedStorage().getLeaderboard(IdentityType.SPACE, 0, 100, 0));
    assertEquals(List.of(space1, space2), spaces);
    assertEquals(2, uncachedStorage().getLeaderboardRank(IdentityType.SPACE, space2));
    assertEquals(0, uncachedStorage().getLeaderboardRank(IdentityType.SPACE, disabledSpace));
  }

  @Test
  public void testPeriodIncludesItsStartAndExcludesItsEnd() {
    createData();

    StandardLeaderboard score = uncachedStorage().getLeaderboardByDates(from, to, IdentityType.USER, 0, 100, 0)
                                              .stream()
                                              .filter(l -> l.getEarnerId().equals(String.valueOf(borders)))
                                              .findFirst()
                                              .orElseThrow();
    assertEquals(3, score.getReputationScore());
  }

  @Test
  public void testLeaderboardIndexColumns() {
    @SuppressWarnings("unchecked")
    List<String> columns = entityManagerService.getEntityManager()
                                               .createNativeQuery("SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.SYSTEM_INDEXINFO"
                                                   + " WHERE INDEX_NAME = 'IDX_GAMIFICATION_ACTIONS_HISTORY_02'"
                                                   + " ORDER BY ORDINAL_POSITION")
                                               .getResultList();
    assertEquals(List.of("EARNER_TYPE", "STATUS", "CREATED_DATE", "EARNER_ID", "ACTION_SCORE", "DOMAIN_ID"), columns);
  }

  private RealizationStorage uncachedStorage() {
    return new RealizationStorage(programStorage, ruleStorage, realizationDAO);
  }

  private void createData() {
    from = new Date(fromDate.getTime() - 30 * DAY);
    to = new Date(from.getTime() + 7 * DAY);
    Date middle = new Date(from.getTime() + DAY);
    programA = newDomain();
    programB = newDomain();
    ruleA = newRule("ruleA", programA.getId());
    ruleB = newRule("ruleB", programB.getId());

    tied1 = newIdentity("tied1", OrganizationIdentityProvider.NAME, true, false);
    tied2 = newIdentity("tied2", OrganizationIdentityProvider.NAME, true, false);
    tied3 = newIdentity("tied3", OrganizationIdentityProvider.NAME, true, false);
    borders = newIdentity("borders", OrganizationIdentityProvider.NAME, true, false);
    other = newIdentity("other", OrganizationIdentityProvider.NAME, true, false);
    disabled = newIdentity("disabled", OrganizationIdentityProvider.NAME, false, false);
    deleted = newIdentity("deleted", OrganizationIdentityProvider.NAME, true, true);
    disabledBehind = newIdentity("disabledBehind", OrganizationIdentityProvider.NAME, false, false);
    noPoints = newIdentity("noPoints", OrganizationIdentityProvider.NAME, true, false);
    rejectedOnly = newIdentity("rejectedOnly", OrganizationIdentityProvider.NAME, true, false);
    zeroScore = newIdentity("zeroScore", OrganizationIdentityProvider.NAME, true, false);
    space1 = newIdentity("space1", SpaceIdentityProvider.NAME, true, false);
    space2 = newIdentity("space2", SpaceIdentityProvider.NAME, true, false);
    disabledSpace = newIdentity("disabledSpace", SpaceIdentityProvider.NAME, false, false);

    newScore(tied1, IdentityType.USER, ruleA, 30, from);
    newScore(tied2, IdentityType.USER, ruleA, 10, middle);
    newScore(tied2, IdentityType.USER, ruleA, 20, middle);
    newScore(tied3, IdentityType.USER, ruleA, 30, middle);
    newScore(borders, IdentityType.USER, ruleA, 1, from);
    newScore(borders, IdentityType.USER, ruleA, 2, new Date(to.getTime() - 1000));
    newScore(borders, IdentityType.USER, ruleA, 100, new Date(from.getTime() - 1000));
    newScore(borders, IdentityType.USER, ruleB, 200, to);
    newScore(other, IdentityType.USER, ruleB, 50, middle);
    newScore(other, IdentityType.USER, ruleB, 1000, middle, RealizationStatus.REJECTED);
    newScore(disabled, IdentityType.USER, ruleA, 500, middle);
    newScore(deleted, IdentityType.USER, ruleB, 400, middle);
    newScore(disabledBehind, IdentityType.USER, ruleA, 5, middle);
    newScore(rejectedOnly, IdentityType.USER, ruleA, 70, middle, RealizationStatus.REJECTED);
    newScore(zeroScore, IdentityType.USER, ruleA, 0, middle);
    newScore(ORPHAN_EARNER_ID, IdentityType.USER, ruleA, 40, middle);
    newScore(space1, IdentityType.SPACE, ruleA, 70, middle);
    newScore(space2, IdentityType.SPACE, ruleB, 60, middle);
    newScore(disabledSpace, IdentityType.SPACE, ruleA, 900, middle);
    restartTransaction();
  }

  private long newIdentity(String remoteId, String providerId, boolean isEnabled, boolean isDeleted) {
    IdentityEntity identity = new IdentityEntity();
    identity.setProviderId(providerId);
    identity.setRemoteId("leaderboard-" + remoteId);
    identity.setEnabled(isEnabled);
    identity.setDeleted(isDeleted);
    identity = ExoContainerContext.getService(IdentityDAO.class).create(identity);
    restartTransaction();
    identities.add(identity);
    return identity.getId();
  }

  private void newScore(long earnerId, IdentityType type, RuleEntity rule, long score, Date date) {
    newScore(earnerId, type, rule, score, date, RealizationStatus.ACCEPTED);
  }

  private void newScore(long earnerId,
                        IdentityType type,
                        RuleEntity rule,
                        long score,
                        Date date,
                        RealizationStatus status) {
    RealizationEntity realization = new RealizationEntity();
    realization.setStatus(status);
    realization.setDomainEntity(programDAO.find(rule.getDomainEntity().getId()));
    realization.setDomain(rule.getDomainEntity().getTitle());
    realization.setReceiver(String.valueOf(earnerId));
    realization.setEarnerId(earnerId);
    realization.setEarnerType(type);
    realization.setActionTitle(rule.getTitle());
    realization.setActionScore(score);
    realization.setGlobalScore(score);
    realization.setRuleEntity(ruleDAO.find(rule.getId()));
    realization.setCreatedBy(PROGRAM_CREATOR);
    realization.setObjectId(OBJECT_ID);
    realization.setCreatedDate(date);
    realization.setType(EntityType.AUTOMATIC);
    realizationDAO.create(realization);
  }

  /**
   * @param type earners type
   * @param periodStart null for all time
   * @param programIds null for all programs
   */
  private void assertLeaderboard(IdentityType type, Date periodStart, Long[] programIds) {
    String context = type + " from " + periodStart + " programs " + Arrays.toString(programIds);
    List<StandardLeaderboard> actual = leaderboard(type, periodStart, programIds, 0, 100);
    List<StandardLeaderboard> former = formerLeaderboard(type, periodStart, programIds);
    assertFalse(context, former.isEmpty());
    assertEquals(context, former, actual);
    assertEquals(context,
                 actual.subList(Math.min(1, actual.size()), Math.min(3, actual.size())),
                 leaderboard(type, periodStart, programIds, 1, 2));

    Map<Long, Long> earnersPerScore = actual.stream()
                                            .collect(Collectors.groupingBy(StandardLeaderboard::getReputationScore,
                                                                           Collectors.counting()));
    List<Long> listed = ids(actual);
    List<Long> earners = new ArrayList<>(identities.stream().map(IdentityEntity::getId).toList());
    earners.add(ORPHAN_EARNER_ID);
    for (Long earnerId : earners) {
      int rank = rank(type, periodStart, programIds, earnerId);
      assertEquals(context + " earner " + earnerId, listed.indexOf(earnerId) + 1, rank);
      int formerRank = formerRank(type, periodStart, programIds, earnerId);
      assertEquals(context + " earner " + earnerId, formerRank == 0, rank == 0);
      if (rank > 0 && earnersPerScore.get(actual.get(rank - 1).getReputationScore()) == 1) {
        assertEquals(context + " earner " + earnerId, formerRank, rank);
      }
    }
  }

  private List<Long> ids(List<StandardLeaderboard> leaderboard) {
    return leaderboard.stream().map(l -> Long.valueOf(l.getEarnerId())).toList();
  }

  private List<StandardLeaderboard> leaderboard(IdentityType type, Date periodStart, Long[] programIds, int offset, int limit) {
    if (programIds == null) {
      return periodStart == null ? uncachedStorage().getLeaderboard(type, offset, limit, 0) :
                                 uncachedStorage().getLeaderboardByDates(periodStart, to, type, offset, limit, 0);
    } else {
      return periodStart == null ? uncachedStorage().getLeaderboardByProgramIds(type, offset, limit, 0, programIds) :
                                 uncachedStorage().getLeaderboardByDatesByProgramIds(periodStart,
                                                                                   to,
                                                                                   type,
                                                                                   offset,
                                                                                   limit,
                                                                                   0,
                                                                                   programIds);
    }
  }

  private int rank(IdentityType type, Date periodStart, Long[] programIds, long earnerId) {
    if (programIds == null) {
      return periodStart == null ? uncachedStorage().getLeaderboardRank(type, earnerId) :
                                 uncachedStorage().getLeaderboardRankByDates(type, earnerId, periodStart, to);
    } else {
      return periodStart == null ? uncachedStorage().getLeaderboardRankByProgramIds(type, earnerId, programIds) :
                                 uncachedStorage().getLeaderboardRankByDatesAndProgramIds(type,
                                                                                       earnerId,
                                                                                       periodStart,
                                                                                       to,
                                                                                       programIds);
    }
  }

  private String formerFilter(Date periodStart, Long[] programIds) {
    return " FROM RealizationEntity g WHERE g.earnerType = :earnerType"
        + " AND NOT EXISTS (SELECT i.id FROM SocIdentityEntity i WHERE i.id = g.earnerId"
        + " AND (i.enabled = false OR i.deleted = true))"
        + " AND g.status = :status"
        + (periodStart == null ? "" : " AND g.createdDate >= :fromDate AND g.createdDate < :toDate")
        + (programIds == null ? "" : " AND g.domainEntity.id IN (:programIds)")
        + " GROUP BY g.earnerId";
  }

  private Query formerQuery(String jpql, IdentityType type, Date periodStart, Long[] programIds) {
    Query query = entityManagerService.getEntityManager().createQuery(jpql);
    query.setParameter("earnerType", type);
    query.setParameter("status", RealizationStatus.ACCEPTED);
    if (periodStart != null) {
      query.setParameter("fromDate", periodStart);
      query.setParameter("toDate", to);
    }
    if (programIds != null) {
      query.setParameter("programIds", Arrays.asList(programIds));
    }
    return query;
  }

  /**
   * Sorted here rather than by the database, which may compare the earner id of
   * a row as a text: ties go to the higher number
   */
  @SuppressWarnings("unchecked")
  private List<StandardLeaderboard> formerLeaderboard(IdentityType type, Date periodStart, Long[] programIds) {
    List<StandardLeaderboard> rows = formerQuery("SELECT new io.meeds.gamification.model.StandardLeaderboard(g.earnerId,"
        + " SUM(g.actionScore))" + formerFilter(periodStart, programIds), type, periodStart, programIds).getResultList();
    Comparator<StandardLeaderboard> order = Comparator.comparingLong(StandardLeaderboard::getReputationScore)
                                                      .thenComparingLong(l -> Long.parseLong(l.getEarnerId()));
    return rows.stream().sorted(order.reversed()).toList();
  }

  private int formerRank(IdentityType type, Date periodStart, Long[] programIds, long earnerId) {
    Query query = formerQuery("SELECT r.rankIndex FROM (SELECT ROW_NUMBER() OVER() AS rankIndex, l.earnerId AS earnerId FROM ("
        + "SELECT g.earnerId AS earnerId, SUM(g.actionScore) AS total" + formerFilter(periodStart, programIds)
        + " ORDER BY total DESC) AS l) AS r WHERE r.earnerId = :earnerId", type, periodStart, programIds);
    query.setParameter("earnerId", earnerId);
    List<?> result = query.getResultList();
    return result.isEmpty() ? 0 : Integer.parseInt(result.get(0).toString());
  }

}
