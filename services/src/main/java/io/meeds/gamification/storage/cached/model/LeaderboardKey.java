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
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import io.meeds.gamification.constant.IdentityType;

/**
 * Identifies a ranking: the earners type, the programs (none for all of them)
 * and the period (no dates for all time). The programs are sorted without
 * duplicates, so that the same set gives the same key.
 */
public record LeaderboardKey(IdentityType identityType, List<Long> programIds, Long fromTime, Long toTime)
    implements Serializable {

  public static LeaderboardKey of(IdentityType identityType, Date fromDate, Date toDate, Long... programIds) {
    return new LeaderboardKey(identityType,
                              Arrays.stream(programIds).sorted().distinct().toList(),
                              fromDate == null ? null : fromDate.getTime(),
                              toDate == null ? null : toDate.getTime());
  }

  public Date fromDate() {
    return fromTime == null ? null : new Date(fromTime);
  }

  public Date toDate() {
    return toTime == null ? null : new Date(toTime);
  }

}
