/**
 * This file is part of the Meeds project (https://meeds.io/).
 *
 * Copyright (C) 2026 Meeds Association contact@meeds.io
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
package io.meeds.gamification.listener;

import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import org.exoplatform.commons.search.index.IndexingService;
import org.exoplatform.services.listener.Event;
import org.exoplatform.social.metadata.model.Metadata;
import org.exoplatform.social.metadata.model.MetadataItem;
import org.exoplatform.social.metadata.model.MetadataObject;
import org.exoplatform.social.metadata.model.MetadataType;

import io.meeds.gamification.model.RuleDTO;
import io.meeds.gamification.search.RuleIndexingServiceConnector;
import io.meeds.gamification.service.RuleService;

@RunWith(MockitoJUnitRunner.class)
public class MetadataListenerTest {

  @Mock
  private RuleService     ruleService;

  @Mock
  private IndexingService indexingService;

  @Test
  public void testUnreadMarkerNeitherReadsNorIndexesTheRule() throws Exception {
    lenient().when(ruleService.findRuleById(1L)).thenReturn(new RuleDTO());
    MetadataItem unreadMarker = ruleMetadataItem("unread", "1");

    for (MetadataListenerBase listener : listeners()) {
      listener.onEvent(new Event<>("social.metadataItem", 0L, unreadMarker));
    }

    verifyNoInteractions(ruleService, indexingService);
  }

  @Test
  public void testOtherMetadataStillReindexTheRule() throws Exception {
    when(ruleService.findRuleById(1L)).thenReturn(new RuleDTO());

    // a tag, a favorite and an item without metadata type
    for (String metadataType : new String[] { "tags", "favorites", null }) {
      for (MetadataListenerBase listener : listeners()) {
        clearInvocations(indexingService);

        listener.onEvent(new Event<>("social.metadataItem", 0L, ruleMetadataItem(metadataType, "1")));

        verify(indexingService).reindex(RuleIndexingServiceConnector.INDEX, "1");
        verifyNoMoreInteractions(indexingService);
      }
    }
  }

  @Test
  public void testOtherMetadataStillUnindexAMissingRule() throws Exception {
    new MetadataItemDeleted(ruleService, indexingService).onEvent(new Event<>("social.metadataItem.deleted",
                                                                              0L,
                                                                              ruleMetadataItem("favorites", "2")));

    verify(indexingService).unindex(RuleIndexingServiceConnector.INDEX, "2");
    verifyNoMoreInteractions(indexingService);
  }

  private List<MetadataListenerBase> listeners() {
    return List.of(new MetadataItemAdded(ruleService, indexingService),
                   new MetadataItemModified(ruleService, indexingService),
                   new MetadataItemDeleted(ruleService, indexingService));
  }

  private MetadataItem ruleMetadataItem(String metadataTypeName, String ruleId) {
    Metadata metadata = null;
    if (metadataTypeName != null) {
      metadata = new Metadata();
      metadata.setType(new MetadataType(1L, metadataTypeName));
    }
    return new MetadataItem(1L, metadata, new MetadataObject("rule", ruleId), 1L, System.currentTimeMillis(), null);
  }

}
