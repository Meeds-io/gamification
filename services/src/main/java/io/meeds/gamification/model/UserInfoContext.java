/**
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2020 - 2023 Meeds Association contact@meeds.io
 *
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
package io.meeds.gamification.model;

import io.meeds.gamification.rest.model.RealizationValidityContext;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

@NoArgsConstructor
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public class UserInfoContext extends UserInfo {

  private boolean                    canView;

  private boolean                    canEdit;

  private boolean                    isAllowedToRealize;

  private boolean                    isMember;

  private boolean                    isRedactor;

  private boolean                    isManager;

  private boolean                    isProgramOwner;

  /**
   * Whether the parent space of the program's space, if any, lets the user join
   * it. Set only for a signed-in user who isn't a member of a program with a
   * space, null otherwise.
   */
  private Boolean                    canJoinSpace;

  private RealizationValidityContext context;

}
