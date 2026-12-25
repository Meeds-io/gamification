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
package io.meeds.gamification.storage.cached.model;

import java.io.Serializable;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

import io.meeds.gamification.model.StandardLeaderboard;

/**
 * The listed earners with their totals, in the order of the list: higher total
 * first, then higher earner id. Holds two numbers per earner.
 */
public class LeaderboardRanking implements Serializable {

  private static final long serialVersionUID = 5176312846060219437L;

  private final long        loadedAt;

  private final long[]      earnerIds;

  private final long[]      totals;

  public LeaderboardRanking(List<StandardLeaderboard> leaderboard, long loadedAt) {
    List<StandardLeaderboard> sorted = leaderboard.stream()
                                                  .sorted(Comparator.comparingLong(StandardLeaderboard::getReputationScore)
                                                                    .thenComparingLong(l -> Long.parseLong(l.getEarnerId()))
                                                                    .reversed())
                                                  .toList();
    this.loadedAt = loadedAt;
    this.earnerIds = sorted.stream().mapToLong(l -> Long.parseLong(l.getEarnerId())).toArray();
    this.totals = sorted.stream().mapToLong(StandardLeaderboard::getReputationScore).toArray();
  }

  public long getLoadedAt() {
    return loadedAt;
  }

  /**
   * @return a list that cannot be modified, of rows that are new objects at each
   *         call and may be changed
   */
  public List<StandardLeaderboard> getPage(int offset, int limit) {
    return IntStream.range(Math.min(offset, earnerIds.length), (int) Math.min((long) offset + limit, earnerIds.length))
                    .mapToObj(i -> new StandardLeaderboard(earnerIds[i], totals[i]))
                    .toList();
  }

  /**
   * The page of the list in which this earner is placed with the given total,
   * instead of where the ranking holds them
   *
   * @param total the total of that earner, null to leave them out of the list
   * @return a list that cannot be modified, of rows that are new objects at each
   *         call and may be changed
   */
  public List<StandardLeaderboard> getPage(int offset, int limit, long earnerId, Long total) {
    int entry = indexOf(earnerId);
    int place = total == null ? -1 : getRank(earnerId, total) - 1;
    int others = earnerIds.length - (entry < 0 ? 0 : 1);
    int size = others + (place < 0 ? 0 : 1);
    return IntStream.range(Math.min(offset, size), (int) Math.min((long) offset + limit, size))
                    .mapToObj(i -> {
                      if (i == place) {
                        return new StandardLeaderboard(earnerId, total);
                      }
                      int other = place >= 0 && i > place ? i - 1 : i;
                      int index = entry >= 0 && other >= entry ? other + 1 : other;
                      return new StandardLeaderboard(earnerIds[index], totals[index]);
                    })
                    .toList();
  }

  /**
   * @param earnerId the earner to place, whose entry here is ignored
   * @param total the total of that earner
   * @return one plus the number of the other earners listed before this total
   */
  public int getRank(long earnerId, long total) {
    int rank = 1;
    for (int i = 0; i < earnerIds.length; i++) {
      if (earnerIds[i] != earnerId && (totals[i] > total || (totals[i] == total && earnerIds[i] > earnerId))) {
        rank++;
      }
    }
    return rank;
  }

  private int indexOf(long earnerId) {
    for (int i = 0; i < earnerIds.length; i++) {
      if (earnerIds[i] == earnerId) {
        return i;
      }
    }
    return -1;
  }

}
