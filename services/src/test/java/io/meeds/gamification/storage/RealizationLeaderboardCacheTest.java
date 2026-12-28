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
package io.meeds.gamification.storage;

import java.io.Serializable;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

import org.junit.Test;

import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.services.cache.CacheService;
import org.exoplatform.services.cache.ExoCache;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.jpa.storage.dao.IdentityDAO;
import org.exoplatform.social.core.jpa.storage.entity.IdentityEntity;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;

import io.meeds.gamification.constant.IdentityType;
import io.meeds.gamification.constant.RealizationStatus;
import io.meeds.gamification.dao.RealizationDAO;
import io.meeds.gamification.entity.ProgramEntity;
import io.meeds.gamification.entity.RealizationEntity;
import io.meeds.gamification.entity.RuleEntity;
import io.meeds.gamification.model.StandardLeaderboard;
import io.meeds.gamification.model.filter.LeaderboardFilter;
import io.meeds.gamification.storage.cached.RealizationCachedStorage;
import io.meeds.gamification.storage.cached.model.LeaderboardKey;
import io.meeds.gamification.storage.cached.model.LeaderboardRanking;
import io.meeds.gamification.test.AbstractServiceTest;

public class RealizationLeaderboardCacheTest extends AbstractServiceTest { // NOSONAR

  private final List<IdentityEntity> identities = new ArrayList<>();

  private final AtomicInteger        loads      = new AtomicInteger();

  private long                       time;

  private RealizationStorage         storage;

  private ProgramEntity              program;

  private RuleEntity                 rule;

  @Override
  public void setUp() throws Exception {
    super.setUp();
    loads.set(0);
    time = System.currentTimeMillis();
    storage = new RealizationCachedStorage(programStorage,
                                           ruleStorage,
                                           realizationDAO,
                                           ExoContainerContext.getService(CacheService.class)) {
      @Override
      protected LeaderboardRanking loadRanking(LeaderboardKey key, long loadedAt) {
        loads.incrementAndGet();
        return super.loadRanking(key, loadedAt);
      }

      @Override
      protected long now() {
        return time;
      }
    };
    program = newDomain();
    rule = newRule("rule", program.getId());
  }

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
  public void testListsAndRanksShareOneLoad() {
    long first = newEarner("first", 2);
    long second = newEarner("second", 1);

    assertEquals(List.of(first, second), list());
    assertEquals(List.of(first, second), list());
    assertEquals(1, rank(first));
    assertEquals(2, rank(second));
    assertEquals(List.of(new StandardLeaderboard(second, 50)), storage.getLeaderboard(IdentityType.USER, 1, 5, 0));
    assertTrue(storage.getLeaderboard(IdentityType.USER, 5, 5, 0).isEmpty());
    assertEquals(1, loads.get());
  }

  @Test
  public void testOwnContributionsCountAtOnce() {
    long first = newEarner("first", 2);
    long second = newEarner("second", 1);
    long newcomer = newEarner("newcomer", 0);
    assertEquals(List.of(first, second), list());
    assertEquals(0, rank(newcomer));

    // a first contribution, tied with the second earner: the higher id first
    addScores(newcomer, 1);
    assertEquals(2, rank(newcomer));
    addScores(newcomer, 2);
    assertEquals(1, rank(newcomer));
    addScores(second, 2);
    assertEquals(1, rank(second));

    assertEquals(List.of(first, second), list());
    assertEquals(1, loads.get());
  }

  @Test
  public void testOwnRejectedContributionCountsAtOnce() {
    long first = newEarner("first", 2);
    long second = newEarner("second", 1);
    assertEquals(List.of(first, second), list());

    // tied with the second earner, who has the higher id
    RealizationEntity cancelled = realizationDAO.findAll()
                                                .stream()
                                                .filter(r -> r.getEarnerId() == first)
                                                .findFirst()
                                                .orElseThrow();
    cancelled.setStatus(RealizationStatus.REJECTED);
    realizationDAO.update(cancelled);
    restartTransaction();
    assertEquals(2, rank(first));
  }

  @Test
  public void testTiedRanksFollowTheListOrder() {
    long first = newEarner("first", 1);
    long second = newEarner("second", 1);
    long later = newEarner("later", 0);
    assertEquals(List.of(second, first), list());

    addScores(later, 1);
    assertEquals(1, rank(later));
    assertEquals(1, rank(second));
    assertEquals(2, rank(first));
  }

  @Test
  public void testDisabledEarnerLosesTheRankAtOnceAndTheListLater() {
    long first = newEarner("first", 2);
    long second = newEarner("second", 1);
    assertEquals(2, rank(second));

    disable(first);
    assertEquals(0, rank(first));
    assertEquals(List.of(first, second), list());
    assertEquals(2, rank(second));

    time += RealizationCachedStorage.LEADERBOARD_MAX_AGE;
    assertEquals(List.of(second), list());
    assertEquals(1, rank(second));
  }

  @Test
  public void testRankingExpiresAfterFiveMinutes() {
    long first = newEarner("first", 1);
    assertEquals(List.of(first), list());
    long second = newEarner("second", 2);

    time += 299999;
    assertEquals(List.of(first), list());
    assertEquals(1, loads.get());

    time += 1;
    assertEquals(List.of(second, first), list());
    assertEquals(List.of(second, first), list());
    assertEquals(2, loads.get());
  }

  @Test
  public void testSameProgramsGiveOneRanking() {
    long first = newEarner("first", 1);
    ProgramEntity other = newDomain();
    Date from = new Date(fromDate.getTime() - 1000);

    assertEquals(1, storage.getLeaderboardByProgramIds(IdentityType.USER, 0, 10, 0, program.getId(), other.getId()).size());
    assertEquals(1, storage.getLeaderboardByProgramIds(IdentityType.USER, 0, 10, 0, other.getId(), program.getId()).size());
    assertEquals(1,
                 storage.getLeaderboardRankByProgramIds(IdentityType.USER, first, other.getId(), program.getId(), other.getId()));
    assertEquals(1, loads.get());

    storage.getLeaderboardByDatesByProgramIds(from, toDate, IdentityType.USER, 0, 10, 0, program.getId());
    storage.getLeaderboardByDatesByProgramIds(new Date(from.getTime()),
                                              new Date(toDate.getTime()),
                                              IdentityType.USER,
                                              0,
                                              10,
                                              0,
                                              program.getId());
    assertEquals(2, loads.get());
    assertTrue(storage.getLeaderboardByProgramIds(IdentityType.USER, 0, 10, 0).isEmpty());
    assertEquals(0, storage.getLeaderboardRankByProgramIds(IdentityType.USER, first));
  }

  @Test
  public void testRewardScoresAreNotTakenFromTheRanking() {
    long first = newEarner("first", 1);
    Date from = new Date(fromDate.getTime() - 1000);
    storage.getLeaderboardByDates(from, toDate, IdentityType.USER, 0, 10, 0);

    addScores(first, 1);
    assertEquals(Long.valueOf(100),
                 storage.getScoresByIdentityIdsAndBetweenDates(List.of(String.valueOf(first)), from, toDate).get(first));
    assertEquals(100, storage.getScoreByIdentityIdAndBetweenDates(String.valueOf(first), from, toDate));
    assertEquals(50, storage.getLeaderboardByDates(from, toDate, IdentityType.USER, 0, 10, 0).get(0).getReputationScore());
  }

  @Test
  public void testListByProgramOfAPeriodIsLoadedOnce() throws Exception {
    newEarner("first", 1);
    LeaderboardFilter filter = new LeaderboardFilter();
    filter.setProgramId(program.getId());
    filter.setPeriod("WEEK");
    assertEquals(1, realizationService.getLeaderboard(filter, null).size());

    newEarner("second", 1);
    Thread.sleep(5);
    assertEquals(1, realizationService.getLeaderboard(filter, null).size());
  }

  @Test
  public void testHiddenSpaceIsFilteredForEachViewerOfOneRanking() throws Exception {
    addSpaceScore(1001);
    addSpaceScore(1002);
    IdentityManager spaceIdentities = mock(IdentityManager.class);
    SpaceService spaces = mock(SpaceService.class);
    for (long earnerId : new long[] { 1001, 1002 }) {
      Identity identity = new Identity(String.valueOf(earnerId));
      identity.setRemoteId("space" + earnerId);
      when(spaceIdentities.getIdentity(earnerId)).thenReturn(identity);
      Space space = new Space();
      space.setPrettyName("space" + earnerId);
      space.setVisibility(earnerId == 1002 ? Space.HIDDEN : Space.PRIVATE);
      when(spaces.getSpaceByPrettyName("space" + earnerId)).thenReturn(space);
      when(spaces.isMember(space, "member")).thenReturn(true);
    }
    Object formerIdentityManager = swapServiceField("identityManager", spaceIdentities);
    Object formerSpaceService = swapServiceField("spaceService", spaces);
    try {
      LeaderboardFilter filter = new LeaderboardFilter();
      filter.setIdentityType(IdentityType.SPACE);
      filter.setPeriod("ALL");

      assertEquals(2, realizationService.getLeaderboard(filter, "member").size());
      assertEquals(1, realizationService.getLeaderboard(filter, "stranger").size());
      assertEquals(2, realizationService.getLeaderboard(filter, "member").size());
    } finally {
      swapServiceField("identityManager", formerIdentityManager);
      swapServiceField("spaceService", formerSpaceService);
    }
  }

  @Test
  public void testListShowsTheAskingEarnerWithTheirPointsOfNow() {
    long first = newEarner("first", 3);
    long second = newEarner("second", 2);
    long third = newEarner("third", 1);
    long newcomer = newEarner("newcomer", 0);
    List<StandardLeaderboard> cached = page(0, 10, 0);
    assertEquals(List.of(first, second, third), ids(cached));

    addScores(third, 3);
    assertEquals(List.of(score(third, 200), score(first, 150), score(second, 100)), page(0, 10, third));
    assertEquals(cached, page(0, 10, 0));
    assertEquals(cached, page(0, 10, first));

    addScores(newcomer, 5);
    assertEquals(List.of(score(newcomer, 250), score(first, 150), score(second, 100), score(third, 50)),
                 page(0, 10, newcomer));
    assertEquals(1, loads.get());
  }

  @Test
  public void testEarnerEnteringThePodiumIsOnIt() {
    long first = newEarner("first", 4);
    long second = newEarner("second", 3);
    newEarner("third", 2);
    long fourth = newEarner("fourth", 1);
    assertEquals(3, page(0, 3, 0).size());

    addScores(fourth, 2);
    assertEquals(List.of(score(first, 200), score(fourth, 150), score(second, 150)), page(0, 3, fourth));
  }

  @Test
  public void testPagesOfAMovedEarnerHaveNoDuplicateNorHole() {
    long first = newEarner("first", 4);
    long second = newEarner("second", 3);
    long third = newEarner("third", 2);
    long fourth = newEarner("fourth", 1);
    assertEquals(List.of(third, fourth), ids(page(2, 2, 0)));

    addScores(fourth, 2);
    assertEquals(List.of(first, fourth), ids(page(0, 2, fourth)));
    assertEquals(List.of(second, third), ids(page(2, 2, fourth)));
    assertTrue(page(4, 2, fourth).isEmpty());
  }

  @Test
  public void testAskingEarnerWithoutPointsOrDisabledIsNotListed() {
    long first = newEarner("first", 3);
    long rejected = newEarner("rejected", 2);
    long disabled = newEarner("disabled", 1);
    assertEquals(List.of(first, rejected, disabled), list());

    reject(rejected);
    disable(disabled);
    assertEquals(List.of(first, disabled), ids(page(0, 10, rejected)));
    assertEquals(List.of(first, rejected), ids(page(0, 10, disabled)));
    assertEquals(List.of(first, rejected, disabled), list());
  }

  @Test
  public void testTiedAskingEarnerIsAtTheSamePlaceAsInTheList() {
    long first = newEarner("first", 2);
    long second = newEarner("second", 1);
    long third = newEarner("third", 2);
    assertEquals(List.of(third, first, second), list());

    addScores(second, 1);
    List<StandardLeaderboard> asked = page(0, 10, second);
    time += RealizationCachedStorage.LEADERBOARD_MAX_AGE;
    assertEquals(List.of(third, second, first), list());
    assertEquals(page(0, 10, 0), asked);
  }

  @Test
  public void testNoTotalIsReadForASpaceListNorWithoutEarner() throws Exception {
    RealizationDAO dao = mock(RealizationDAO.class);
    RealizationStorage mockedStorage = new RealizationStorage(programStorage, ruleStorage, dao);
    Object formerStorage = swapServiceField("realizationStorage", mockedStorage);
    try {
      LeaderboardFilter filter = new LeaderboardFilter();
      filter.setIdentityType(IdentityType.SPACE);
      filter.setIdentityId(1L);
      for (String period : new String[] { "ALL", "WEEK" }) {
        filter.setPeriod(period);
        filter.setProgramId(null);
        realizationService.getLeaderboard(filter, "member");
        filter.setProgramId(program.getId());
        realizationService.getLeaderboard(filter, "member");
      }
      filter.setIdentityType(IdentityType.USER);
      filter.setIdentityId(null);
      realizationService.getLeaderboard(filter, "member");
    } finally {
      swapServiceField("realizationStorage", formerStorage);
    }
    assertFalse(mockingDetails(dao).getInvocations()
                                   .stream()
                                   .anyMatch(i -> i.getMethod().getName().equals("getLeaderboardTotal")));
    assertFalse(mockingDetails(dao).getInvocations().isEmpty());
  }

  @Test
  public void testSimultaneousRequestsShareOneLoad() throws Exception {
    CountDownLatch loading = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    RealizationStorage slowStorage = new RealizationCachedStorage(programStorage,
                                                                  ruleStorage,
                                                                  mock(RealizationDAO.class),
                                                                  ExoContainerContext.getService(CacheService.class)) {
      @Override
      protected LeaderboardRanking loadRanking(LeaderboardKey key, long loadedAt) {
        loads.incrementAndGet();
        loading.countDown();
        await(release);
        return new LeaderboardRanking(List.of(score(1, 50)), loadedAt);
      }
    };
    AtomicReference<List<StandardLeaderboard>> firstPage = new AtomicReference<>();
    AtomicReference<List<StandardLeaderboard>> secondPage = new AtomicReference<>();
    Thread first = new Thread(() -> firstPage.set(slowStorage.getLeaderboard(IdentityType.USER, 0, 10, 0)));
    Thread second = new Thread(() -> secondPage.set(slowStorage.getLeaderboard(IdentityType.USER, 0, 10, 0)));
    try {
      first.start();
      await(loading);
      second.start();
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
      while (!isWaitingForALoad(second) && loads.get() < 2 && second.isAlive() && System.nanoTime() < deadline) {
        Thread.onSpinWait();
      }
    } finally {
      release.countDown();
      first.join(10000);
      second.join(10000);
    }
    assertEquals(1, loads.get());
    assertEquals(List.of(score(1, 50)), firstPage.get());
    assertEquals(List.of(score(1, 50)), secondPage.get());
  }

  @Test
  @SuppressWarnings("unchecked")
  public void testRankingsStayOnTheirNode() {
    Map<Object, Object> entries = new HashMap<>();
    ExoCache<Serializable, Object> cache = mock(ExoCache.class);
    when(cache.get(any())).thenAnswer(i -> entries.get(i.getArgument(0)));
    doAnswer(i -> entries.put(i.getArgument(0), i.getArgument(1))).when(cache).putLocal(any(), any());
    CacheService cacheService = mock(CacheService.class);
    doReturn(mock(ExoCache.class)).when(cacheService).getCacheInstance(any());
    doReturn(cache).when(cacheService).getCacheInstance(RealizationCachedStorage.LEADERBOARD_CACHE_NAME);
    RealizationStorage recordedStorage = new RealizationCachedStorage(programStorage,
                                                                      ruleStorage,
                                                                      mock(RealizationDAO.class),
                                                                      cacheService) {
      @Override
      protected LeaderboardRanking loadRanking(LeaderboardKey key, long loadedAt) {
        loads.incrementAndGet();
        return super.loadRanking(key, loadedAt);
      }

      @Override
      protected long now() {
        return time;
      }
    };

    recordedStorage.getLeaderboard(IdentityType.USER, 0, 10, 0);
    time += RealizationCachedStorage.LEADERBOARD_MAX_AGE;
    recordedStorage.getLeaderboard(IdentityType.USER, 0, 10, 0);

    assertEquals(2, loads.get());
    assertEquals(Set.of("get", "putLocal"),
                 mockingDetails(cache).getInvocations()
                                      .stream()
                                      .map(i -> i.getMethod().getName())
                                      .filter(name -> !name.equals("getName") && !name.equals("addRemoteChangeListener"))
                                      .collect(Collectors.toSet()));
  }

  @Test
  public void testUnknownEarnerHasNoRank() {
    assertEquals(0, realizationService.getLeaderboardRank(987654321L, null, null, null, null));
  }

  private void addSpaceScore(long earnerId) {
    RealizationEntity realization = newRealizationByRuleByEarnerId(ruleDAO.find(rule.getId()), String.valueOf(earnerId));
    realization = realizationDAO.find(realization.getId());
    realization.setEarnerType(IdentityType.SPACE);
    realizationDAO.update(realization);
    restartTransaction();
  }

  private Object swapServiceField(String name, Object value) throws ReflectiveOperationException {
    Field field = realizationService.getClass().getDeclaredField(name);
    field.setAccessible(true); // NOSONAR
    Object former = field.get(realizationService);
    field.set(realizationService, value); // NOSONAR
    return former;
  }

  private long newEarner(String remoteId, int contributions) {
    IdentityEntity identity = new IdentityEntity();
    identity.setProviderId(OrganizationIdentityProvider.NAME);
    identity.setRemoteId("ranking-" + remoteId);
    identity.setEnabled(true);
    identity.setDeleted(false);
    identity = ExoContainerContext.getService(IdentityDAO.class).create(identity);
    restartTransaction();
    identities.add(identity);
    addScores(identity.getId(), contributions);
    return identity.getId();
  }

  private void addScores(long earnerId, int contributions) {
    for (int i = 0; i < contributions; i++) {
      newRealizationByRuleByEarnerId(ruleDAO.find(rule.getId()), String.valueOf(earnerId));
    }
  }

  private void disable(long earnerId) {
    IdentityDAO identityDAO = ExoContainerContext.getService(IdentityDAO.class);
    IdentityEntity identity = identityDAO.find(earnerId);
    identity.setEnabled(false);
    identityDAO.update(identity);
    restartTransaction();
  }

  private static void await(CountDownLatch latch) {
    try {
      assertTrue(latch.await(10, TimeUnit.SECONDS));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  private static boolean isWaitingForALoad(Thread thread) {
    return thread.getState() == Thread.State.WAITING
        && Arrays.stream(thread.getStackTrace()).anyMatch(e -> e.getClassName().equals(FutureTask.class.getName()));
  }

  private void reject(long earnerId) {
    realizationDAO.findAll()
                  .stream()
                  .filter(r -> r.getEarnerId() == earnerId)
                  .forEach(r -> {
                    r.setStatus(RealizationStatus.REJECTED);
                    realizationDAO.update(r);
                  });
    restartTransaction();
  }

  private List<StandardLeaderboard> page(int offset, int limit, long earnerId) {
    return storage.getLeaderboard(IdentityType.USER, offset, limit, earnerId);
  }

  private List<Long> ids(List<StandardLeaderboard> leaderboard) {
    return leaderboard.stream().map(l -> Long.valueOf(l.getEarnerId())).toList();
  }

  private StandardLeaderboard score(long earnerId, long total) {
    return new StandardLeaderboard(earnerId, total);
  }

  private int rank(long earnerId) {
    return storage.getLeaderboardRank(IdentityType.USER, earnerId);
  }

  private List<Long> list() {
    return ids(page(0, 10, 0));
  }

}
