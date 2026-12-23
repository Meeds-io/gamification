/*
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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 */
package io.meeds.gamification.storage.cached;

import org.exoplatform.commons.ObjectAlreadyExistsException;
import org.exoplatform.commons.cache.future.FutureExoCache;
import org.exoplatform.commons.cache.future.Loader;
import org.exoplatform.services.cache.CacheService;
import org.exoplatform.services.cache.ExoCache;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;

import io.meeds.gamification.dao.ConnectorAccountDAO;
import io.meeds.gamification.model.ConnectorAccount;
import io.meeds.gamification.storage.ConnectorAccountStorage;
import io.meeds.gamification.storage.cached.model.ConnectorAccountCachedKey;
import io.meeds.gamification.storage.cached.model.NoConnectorAccount;

public class ConnectorAccountCachedStorage extends ConnectorAccountStorage {

  private static final Log                                          LOG                            =
                                                                        ExoLogger.getLogger(ConnectorAccountCachedStorage.class);

  public static final String                                        CONNECTOR_CACHE_NAME           = "gamification.connectors";

  public static final String                                        CONNECTOR_ACCOUNT_BY_REMOTE_ID = "accountByRemoteId";

  public static final String                                        CONNECTOR_REMOTE_CONTEXT       = "remoteId";

  public static final String                                        CONNECTOR_LOCAL_CONTEXT        = "userId";

  private FutureExoCache<ConnectorAccountCachedKey, Object, String> futureCache;

  public ConnectorAccountCachedStorage(ConnectorAccountDAO connectorAccountDAO, CacheService cacheService) {
    super(connectorAccountDAO);

    ExoCache<ConnectorAccountCachedKey, Object> cacheInstance = cacheService.getCacheInstance(CONNECTOR_CACHE_NAME);
    this.futureCache = new FutureExoCache<>(new Loader<>() {
      public Object retrieve(String context, ConnectorAccountCachedKey key) throws Exception {
        if (CONNECTOR_REMOTE_CONTEXT.equals(context)) {
          return orNoAccount(ConnectorAccountCachedStorage.super.getConnectorRemoteId(key.getConnectorName(), key.getUserId()));
        } else if (CONNECTOR_ACCOUNT_BY_REMOTE_ID.equals(context)) {
          return orNoAccount(ConnectorAccountCachedStorage.super.getConnectorAccount(key.getConnectorName(), key.getUserId()));
        } else if (CONNECTOR_LOCAL_CONTEXT.equals(context)) {
          return ConnectorAccountCachedStorage.super.getUserIdentityId(key.getConnectorName(), key.getRemoteId());
        } else {
          throw new UnsupportedOperationException();
        }
      }
    }, cacheInstance);
  }

  @Override
  public String getConnectorRemoteId(String connectorName, long userId) {
    ConnectorAccountCachedKey cacheKey = new ConnectorAccountCachedKey(connectorName, userId, false);
    try {
      Object cachedValue = this.futureCache.get(CONNECTOR_REMOTE_CONTEXT, cacheKey);
      return cachedValue instanceof String remoteId ? remoteId : null;
    } catch (Exception e) {
      LOG.warn("Error when getting connector remote Id cache", e);
    }
    return null;
  }

  @Override
  public ConnectorAccount getConnectorAccount(String connectorName, long userId) {
    ConnectorAccountCachedKey cacheKey = new ConnectorAccountCachedKey(connectorName, userId, true);
    try {
      Object cachedValue = this.futureCache.get(CONNECTOR_ACCOUNT_BY_REMOTE_ID, cacheKey);
      return cachedValue instanceof ConnectorAccount connectorAccount ? connectorAccount : null;
    } catch (Exception e) {
      LOG.warn("Error when getting connector remote Id cache", e);
    }
    return null;
  }

  @Override
  public long getUserIdentityId(String connectorName, String connectorRemoteId) {
    ConnectorAccountCachedKey cacheKey = new ConnectorAccountCachedKey(connectorName, connectorRemoteId);
    try {
      return (long) this.futureCache.get(CONNECTOR_LOCAL_CONTEXT, cacheKey);
    } catch (Exception e) {
      LOG.warn("Error when getting connector user Id cache", e);
    }
    return 0;
  }

  @Override
  public void saveConnectorAccount(ConnectorAccount connectorAccount) throws ObjectAlreadyExistsException {
    String connectorName = connectorAccount.getConnectorName();
    long userId = connectorAccount.getUserId();
    try {
      super.saveConnectorAccount(connectorAccount);
    } finally {
      evictAccount(connectorName, userId, connectorAccount.getRemoteId());
    }
  }

  @Override
  public ConnectorAccount deleteConnectorAccount(String connectorName, String connectorRemoteId) {
    // Read before the deletion: the returned account doesn't carry the user
    long userId = super.getUserIdentityId(connectorName, connectorRemoteId);
    try {
      return super.deleteConnectorAccount(connectorName, connectorRemoteId);
    } finally {
      evictAccount(connectorName, userId, connectorRemoteId);
    }
  }

  private static Object orNoAccount(Object value) {
    return value == null ? new NoConnectorAccount() : value;
  }

  private void evictAccount(String connectorName, long userId, String remoteId) {
    try {
      evict(new ConnectorAccountCachedKey(connectorName, userId, false));
      evict(new ConnectorAccountCachedKey(connectorName, userId, true));
      if (remoteId != null) {
        evict(new ConnectorAccountCachedKey(connectorName, remoteId));
      }
    } catch (Exception e) {
      LOG.warn("Unable to clean cache entries for connector {} and user identity id {}. Clean all cache entries to preserve coherence.",
               connectorName,
               userId,
               e);
      this.futureCache.clearFutures();
      this.futureCache.clear();
    }
  }

  private void evict(ConnectorAccountCachedKey key) {
    // A load running now read the former state: it must not put it back
    this.futureCache.removeFuture(key);
    this.futureCache.remove(key);
  }
}
