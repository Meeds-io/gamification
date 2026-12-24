/*
 * This file is part of the Meeds project (https://meeds.io/).
 * Copyright (C) 2020 - 2023 Meeds Association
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

import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.Serializable;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import org.exoplatform.commons.ObjectAlreadyExistsException;
import org.exoplatform.services.cache.CacheService;
import org.exoplatform.services.cache.ExoCache;
import org.exoplatform.services.cache.concurrent.ConcurrentFIFOExoCache;

import io.meeds.gamification.dao.ConnectorAccountDAO;
import io.meeds.gamification.entity.ConnectorAccountEntity;
import io.meeds.gamification.model.ConnectorAccount;
import io.meeds.gamification.storage.cached.ConnectorAccountCachedStorage;
import io.meeds.gamification.storage.cached.model.ConnectorAccountCachedKey;
import io.meeds.gamification.test.AbstractServiceTest;

@RunWith(MockitoJUnitRunner.Silent.class)
public class ConnectorAccountStorageTest extends AbstractServiceTest {

  @Mock
  CacheService                  cacheService;

  @Mock
  ConnectorAccountDAO           connectorAccountDAO;

  ConnectorAccountCachedStorage connectorAccountStorage;

  ExoCache<Serializable, Object> cache;

  @Before
  public void setUp() throws Exception { // NOSONAR
    cache = spy(new ConcurrentFIFOExoCache<>("gamification.connectors", 500));
    when(cacheService.getCacheInstance(any())).thenAnswer(invocation -> cache);
    connectorAccountStorage = new ConnectorAccountCachedStorage(connectorAccountDAO, cacheService);
  }

  @Test
  public void TestDeleteConnectorAccount() { // NOSONAR
    long connectorAccountId = 2L;

    ConnectorAccountEntity connectorAccountEntity = new ConnectorAccountEntity();
    connectorAccountEntity.setId(connectorAccountId);
    connectorAccountEntity.setConnectorName("connectorName");
    connectorAccountEntity.setUserId(2L);
    connectorAccountEntity.setRemoteId("connectorRemoteId");

    when(connectorAccountDAO.getConnectorAccountByNameAndRemoteId("connectorName",
                                                                  "connectorRemoteId")).thenReturn(connectorAccountEntity);
    when(connectorAccountDAO.getConnectorRemoteId("connectorName", 2L)).thenReturn("connectorRemoteId");
    when(connectorAccountDAO.getAssociatedUserIdentityId("connectorName", "connectorRemoteId")).thenReturn(2L);

    String remoteId = connectorAccountStorage.getConnectorRemoteId("connectorName", 2L);
    assertEquals("connectorRemoteId", remoteId);
    verify(connectorAccountDAO, times(1)).getConnectorRemoteId("connectorName", 2L);

    long userId = connectorAccountStorage.getUserIdentityId("connectorName", "connectorRemoteId");
    assertEquals(2L, userId);

    // Verify cache
    connectorAccountStorage.getConnectorRemoteId("connectorName", 2L);
    verify(connectorAccountDAO, times(1)).getConnectorRemoteId("connectorName", 2L);

    // Delete connector account
    connectorAccountStorage.deleteConnectorAccount("connectorName", "connectorRemoteId");
    verify(connectorAccountDAO, times(1)).delete(any());
    when(connectorAccountDAO.getConnectorRemoteId("connectorName", 2L)).thenReturn(null);
    when(connectorAccountDAO.getAssociatedUserIdentityId("connectorName", "connectorRemoteId")).thenReturn(0L);

    // Verify that cache is cleared
    connectorAccountStorage.getConnectorRemoteId("connectorName", 2L);
    verify(connectorAccountDAO, times(2)).getConnectorRemoteId("connectorName", 2L);

    connectorAccountStorage.getUserIdentityId("connectorName", "connectorRemoteId");
    // Once to load, once to find the user of the deleted account, once to reload the evicted entry
    verify(connectorAccountDAO, times(3)).getAssociatedUserIdentityId("connectorName", "connectorRemoteId");
  }

  @Test
  public void testNoLinkedAccountIsReadOnce() {
    for (int i = 0; i < 3; i++) {
      for (String connectorName : new String[] { "github", "twitter" }) {
        assertNull(connectorAccountStorage.getConnectorRemoteId(connectorName, 2L));
        assertNull(connectorAccountStorage.getConnectorAccount(connectorName, 2L));
      }
    }
    verify(connectorAccountDAO, times(1)).getConnectorRemoteId("github", 2L);
    verify(connectorAccountDAO, times(1)).getConnectorRemoteId("twitter", 2L);
    verify(connectorAccountDAO, times(1)).getConnectorAccountByNameAndUserId("github", 2L);
    verify(connectorAccountDAO, times(1)).getConnectorAccountByNameAndUserId("twitter", 2L);
  }

  @Test
  public void testLinkedAccountIsReturnedUnchanged() {
    ConnectorAccountEntity entity = newEntity("github", "remote", 2L);
    when(connectorAccountDAO.getConnectorRemoteId("github", 2L)).thenReturn("remote");
    when(connectorAccountDAO.getConnectorAccountByNameAndUserId("github", 2L)).thenReturn(entity);
    when(connectorAccountDAO.getAssociatedUserIdentityId("github", "remote")).thenReturn(2L);

    for (int i = 0; i < 2; i++) {
      assertEquals("remote", connectorAccountStorage.getConnectorRemoteId("github", 2L));
      assertEquals("remote", connectorAccountStorage.getConnectorAccount("github", 2L).getRemoteId());
      assertEquals(2L, connectorAccountStorage.getUserIdentityId("github", "remote"));
    }
    verify(connectorAccountDAO, times(1)).getConnectorRemoteId("github", 2L);
    verify(connectorAccountDAO, times(1)).getConnectorAccountByNameAndUserId("github", 2L);
    verify(connectorAccountDAO, times(1)).getAssociatedUserIdentityId("github", "remote");
  }

  @Test
  public void testLinkingAnAccountEvictsTheEntriesOfTheUserAndOfTheRemoteId() throws Exception {
    assertNull(connectorAccountStorage.getConnectorRemoteId("github", 2L));
    assertNull(connectorAccountStorage.getConnectorAccount("github", 2L));
    assertEquals(0L, connectorAccountStorage.getUserIdentityId("github", "remote"));
    assertNull(connectorAccountStorage.getConnectorRemoteId("github", 3L));

    connectorAccountStorage.saveConnectorAccount(new ConnectorAccount("github", "remote", 2L));
    ConnectorAccountEntity entity = newEntity("github", "remote", 2L);
    when(connectorAccountDAO.getConnectorRemoteId("github", 2L)).thenReturn("remote");
    when(connectorAccountDAO.getConnectorAccountByNameAndUserId("github", 2L)).thenReturn(entity);
    when(connectorAccountDAO.getAssociatedUserIdentityId("github", "remote")).thenReturn(2L);

    assertEquals("remote", connectorAccountStorage.getConnectorRemoteId("github", 2L));
    assertEquals("remote", connectorAccountStorage.getConnectorAccount("github", 2L).getRemoteId());
    assertEquals(2L, connectorAccountStorage.getUserIdentityId("github", "remote"));
    // The other users keep their entries
    assertNull(connectorAccountStorage.getConnectorRemoteId("github", 3L));
    verify(connectorAccountDAO, times(1)).getConnectorRemoteId("github", 3L);
  }

  @Test
  public void testRefusedLinkEvictsTheEntries() {
    assertNull(connectorAccountStorage.getConnectorRemoteId("github", 2L));
    assertNull(connectorAccountStorage.getConnectorAccount("github", 2L));
    // The remote id is already linked to another user
    when(connectorAccountDAO.getAssociatedUserIdentityId("github", "remote")).thenReturn(3L);

    assertThrows(ObjectAlreadyExistsException.class,
                 () -> connectorAccountStorage.saveConnectorAccount(new ConnectorAccount("github", "remote", 2L)));

    assertNull(connectorAccountStorage.getConnectorRemoteId("github", 2L));
    assertNull(connectorAccountStorage.getConnectorAccount("github", 2L));
    assertEquals(3L, connectorAccountStorage.getUserIdentityId("github", "remote"));
    verify(connectorAccountDAO, times(2)).getConnectorRemoteId("github", 2L);
    verify(connectorAccountDAO, times(2)).getConnectorAccountByNameAndUserId("github", 2L);
    verify(connectorAccountDAO, times(2)).getAssociatedUserIdentityId("github", "remote");
  }

  @Test
  public void testFailedEvictionClearsTheCache() throws Exception {
    assertNull(connectorAccountStorage.getConnectorRemoteId("github", 2L));
    assertNull(connectorAccountStorage.getConnectorAccount("github", 2L));
    doThrow(new IllegalStateException("Eviction failure")).when(cache)
                                                          .remove(new ConnectorAccountCachedKey("github", 2L, false));

    connectorAccountStorage.saveConnectorAccount(new ConnectorAccount("github", "remote", 2L));
    ConnectorAccountEntity entity = newEntity("github", "remote", 2L);
    when(connectorAccountDAO.getConnectorRemoteId("github", 2L)).thenReturn("remote");
    when(connectorAccountDAO.getConnectorAccountByNameAndUserId("github", 2L)).thenReturn(entity);

    assertEquals("remote", connectorAccountStorage.getConnectorRemoteId("github", 2L));
    assertEquals("remote", connectorAccountStorage.getConnectorAccount("github", 2L).getRemoteId());
  }

  @Test
  public void testUnlinkingAnAccountEvictsTheEntriesOfTheUser() {
    ConnectorAccountEntity entity = newEntity("github", "remote", 2L);
    when(connectorAccountDAO.getConnectorAccountByNameAndUserId("github", 2L)).thenReturn(entity);
    when(connectorAccountDAO.getConnectorAccountByNameAndRemoteId("github", "remote")).thenReturn(entity);
    when(connectorAccountDAO.getAssociatedUserIdentityId("github", "remote")).thenReturn(2L);
    // Only the account of the user is cached, not its remote id
    assertNotNull(connectorAccountStorage.getConnectorAccount("github", 2L));

    connectorAccountStorage.deleteConnectorAccount("github", "remote");
    when(connectorAccountDAO.getConnectorAccountByNameAndUserId("github", 2L)).thenReturn(null);

    assertNull(connectorAccountStorage.getConnectorAccount("github", 2L));
  }

  @Test
  public void testFailedEvictionDoesNotKeepTheAnswerOfARunningLoad() {
    doThrow(new IllegalStateException("Eviction failure")).when(cache)
                                                          .remove(new ConnectorAccountCachedKey("github", 2L, false));
    ConnectorAccountEntity entity = newEntity("github", "remote", 2L);
    AtomicBoolean linked = new AtomicBoolean();
    when(connectorAccountDAO.getConnectorAccountByNameAndUserId("github", 2L)).thenAnswer(invocation -> {
      if (linked.get()) {
        return entity;
      }
      // The account is linked after this load has read that there is none
      connectorAccountStorage.saveConnectorAccount(new ConnectorAccount("github", "remote", 2L));
      linked.set(true);
      return null;
    });

    assertNull(connectorAccountStorage.getConnectorAccount("github", 2L));
    assertEquals("remote", connectorAccountStorage.getConnectorAccount("github", 2L).getRemoteId());
  }

  @Test
  public void testLoadOverlappingALinkDoesNotKeepTheFormerEmptyAnswer() {
    AtomicBoolean linked = new AtomicBoolean();
    when(connectorAccountDAO.getConnectorRemoteId("github", 2L)).thenAnswer(invocation -> {
      if (linked.get()) {
        return "remote";
      }
      // The account is linked after this load has read that there is none
      connectorAccountStorage.saveConnectorAccount(new ConnectorAccount("github", "remote", 2L));
      linked.set(true);
      return null;
    });

    assertNull(connectorAccountStorage.getConnectorRemoteId("github", 2L));
    assertEquals("remote", connectorAccountStorage.getConnectorRemoteId("github", 2L));
  }

  @Test
  public void testLoadOverlappingAnUnlinkDoesNotBringTheFormerUserBack() {
    ConnectorAccountEntity entity = newEntity("github", "remote", 2L);
    AtomicBoolean unlinked = new AtomicBoolean();
    when(connectorAccountDAO.getConnectorAccountByNameAndRemoteId("github", "remote")).thenReturn(entity);
    when(connectorAccountDAO.getAssociatedUserIdentityId("github", "remote")).thenAnswer(invocation -> unlinked.get() ? 0L : 2L);
    when(connectorAccountDAO.getConnectorRemoteId("github", 2L)).thenAnswer(invocation -> {
      // The account is unlinked after this load has read it
      connectorAccountStorage.deleteConnectorAccount("github", "remote");
      unlinked.set(true);
      return "remote";
    });

    assertEquals("remote", connectorAccountStorage.getConnectorRemoteId("github", 2L));
    assertEquals(0L, connectorAccountStorage.getUserIdentityId("github", "remote"));
  }

  private ConnectorAccountEntity newEntity(String connectorName, String remoteId, long userId) {
    ConnectorAccountEntity connectorAccountEntity = new ConnectorAccountEntity();
    connectorAccountEntity.setId(10L);
    connectorAccountEntity.setConnectorName(connectorName);
    connectorAccountEntity.setRemoteId(remoteId);
    connectorAccountEntity.setUserId(userId);
    return connectorAccountEntity;
  }
}
