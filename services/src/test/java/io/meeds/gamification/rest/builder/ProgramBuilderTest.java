/*
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2020 - 2026 Meeds Association contact@meeds.io
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301, USA.
 */
package io.meeds.gamification.rest.builder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import org.exoplatform.commons.utils.CommonsUtils;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;

import io.meeds.gamification.model.ProgramDTO;
import io.meeds.gamification.model.UserInfoContext;
import io.meeds.gamification.service.ProgramService;
import io.meeds.gamification.utils.Utils;

public class ProgramBuilderTest {

  private static final long          PROGRAM_ID = 2L;

  private static final long          SPACE_ID   = 5L;

  private static final String        USERNAME   = "mary";

  private final ProgramService       programService = mock(ProgramService.class);

  private final SpaceService         spaceService   = mock(SpaceService.class);

  private final Space                space          = new Space();

  private MockedStatic<CommonsUtils> commonsUtils;

  private MockedStatic<Utils>        utils;

  @Before
  public void setUp() {
    IdentityManager identityManager = mock(IdentityManager.class);
    Identity identity = new Identity("1");
    identity.setRemoteId(USERNAME);
    when(identityManager.getOrCreateUserIdentity(USERNAME)).thenReturn(identity);

    commonsUtils = Mockito.mockStatic(CommonsUtils.class);
    commonsUtils.when(() -> CommonsUtils.getService(IdentityManager.class)).thenReturn(identityManager);
    commonsUtils.when(() -> CommonsUtils.getService(SpaceService.class)).thenReturn(spaceService);
    utils = Mockito.mockStatic(Utils.class);
    utils.when(() -> Utils.getSpaceById(String.valueOf(SPACE_ID))).thenReturn(space);
  }

  @After
  public void tearDown() {
    utils.close();
    commonsUtils.close();
  }

  @Test
  public void testUserWhoCanJoinTheSpaceOfTheProgram() {
    when(spaceService.canJoinSubspace(space, USERNAME)).thenReturn(true);

    assertEquals(Boolean.TRUE, toUserContext(spaceProgram(), USERNAME).getCanJoinSpace());
  }

  @Test
  public void testUserWhoCannotJoinTheSpaceOfTheProgram() {
    when(spaceService.canJoinSubspace(space, USERNAME)).thenReturn(false);

    assertEquals(Boolean.FALSE, toUserContext(spaceProgram(), USERNAME).getCanJoinSpace());
  }

  @Test
  public void testNotComputedForAMember() {
    when(programService.isProgramMember(PROGRAM_ID, USERNAME)).thenReturn(true);

    assertNull(toUserContext(spaceProgram(), USERNAME).getCanJoinSpace());
    verify(spaceService, never()).canJoinSubspace(any(), anyString());
  }

  @Test
  public void testNotComputedForAnAnonymousReader() {
    assertNull(toUserContext(spaceProgram(), null).getCanJoinSpace());
    verify(spaceService, never()).canJoinSubspace(any(), any());
  }

  @Test
  public void testNotComputedForAProgramWithoutSpace() {
    ProgramDTO program = spaceProgram();
    program.setOpen(true);
    program.setSpaceId(0);

    assertNull(toUserContext(program, USERNAME).getCanJoinSpace());
    verify(spaceService, never()).canJoinSubspace(any(), any());
  }

  private ProgramDTO spaceProgram() {
    ProgramDTO program = new ProgramDTO();
    program.setId(PROGRAM_ID);
    program.setSpaceId(SPACE_ID);
    return program;
  }

  private UserInfoContext toUserContext(ProgramDTO program, String username) {
    return ProgramBuilder.toUserContext(programService, program, username);
  }

}
