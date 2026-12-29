<!--

  This file is part of the Meeds project (https://meeds.io/).
  
  Copyright (C) 2023 Meeds Association contact@meeds.io
  
  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU Lesser General Public
  License as published by the Free Software Foundation; either
  version 3 of the License, or (at your option) any later version.
  
  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
  Lesser General Public License for more details.
  
  You should have received a copy of the GNU Lesser General Public License
  along with this program; if not, write to the Free Software Foundation,
  Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.

-->
<template>
  <div>
    <div class="d-flex">
      <v-tabs
        v-model="selectedPeriod"
        :show-arrows="mobile"
        class="flex-grow-1 flex-shrink-1 width-auto">
        <v-tab
          v-for="p in periods"
          :key="p.value"
          :value="p.value"
          :href="`#${p.value}`"
          class="overflow-hidden px-2">
          <span class="text-none">{{ p.text }}</span>
        </v-tab>
        <v-tabs-slider color="secondary" />
      </v-tabs>
      <v-btn
        :aria-label="isAllPrograms && $t('gamification.overview.programsFilter.drawer.title') || `${$t('gamification.overview.programsFilter.drawer.title')} (1)`"
        small
        :icon="isAllPrograms"
        :class="!isAllPrograms && 'pa-0' || 'my-auto'"
        height="auto"
        width="auto"
        text
        class="ms-auto flex-grow-0 flex-shrink-0"
        @click="$refs.programSelectorDrawer.open()">
        <v-icon :class="!isAllPrograms && 'primary--text me-1' || 'icon-default-color'" size="16">
          fa-sliders-h
        </v-icon>
        <span
          v-if="!isAllPrograms"
          class="caption">
          (1)
        </span>
      </v-btn>
    </div>
    <v-tabs-items v-model="selectedPeriod">
      <v-tab-item
        v-for="p in periods"
        :id="p.value"
        :key="p.value"
        :value="p.value">
        <v-progress-linear v-if="loading" indeterminate />
        <users-leaderboard-profiles
          v-if="!selectionChanged"
          :users="users"
          :current-rank="!loading && currentRank"
          :period="p.value"
          :embedded="embedded" />
      </v-tab-item>
    </v-tabs-items>
    <v-card-actions v-if="canLoadMore && !embedded">
      <v-spacer />
      <v-btn
        :loading="loading"
        class="primary--text"
        outlined
        link
        @click="loadMore">
        {{ $t('exoplatform.gamification.leaderboard.showMore') }}
      </v-btn>
      <v-spacer />
    </v-card-actions>
    <users-leaderboard-program-selector-drawer
      ref="programSelectorDrawer"
      v-model="programId"
      :go-back-button="embedded" />
  </div>
</template>
<script>
export default {
  props: {
    period: {
      type: String,
      default: null,
    },
    pageSize: {
      type: Number,
      default: () => 10,
    },
    embedded: {
      type: Boolean,
      default: false,
    },
  },
  data: () => ({
    users: [],
    limit: 10,
    programId: '0',
    currentRank: null,
    loading: false,
    selectionChanged: false,
    selectedPeriod: 'week',
  }),
  computed: {
    periods() {
      return [{
        value: 'week',
        text: this.$t('exoplatform.gamification.leaderboard.selectedPeriod.WEEK'),
      },{
        value: 'month',
        text: this.$t('exoplatform.gamification.leaderboard.selectedPeriod.MONTH'),
      },{
        value: 'quarter',
        text: this.$t('exoplatform.gamification.leaderboard.selectedPeriod.QUARTER'),
      },{
        value: 'all',
        text: this.$t('exoplatform.gamification.leaderboard.selectedPeriod.ALL'),
      }];
    },
    hasMore() {
      return this.users && this.limit <= this.users.length;
    },
    canLoadMore() {
      return !this.selectionChanged && this.hasMore;
    },
    isAllPrograms() {
      return this.programId === '0';
    },
  },
  watch: {
    selectedPeriod(newVal, oldVal) {
      if (oldVal && !this.loading) {
        this.selectionChanged = true;
        this.refreshBoard(this.pageSize);
      }
    },
    programId(newVal, oldVal) {
      if (oldVal && !this.loading) {
        this.selectionChanged = true;
        this.refreshBoard(this.pageSize);
      }
    },
    loading() {
      this.$emit('loading', this.loading);
    },
    hasMore() {
      this.$emit('has-more', this.hasMore);
    },
  },
  created() {
    this.limit = this.pageSize;
    this.loading = true;
    if (this.period) {
      this.selectedPeriod = this.period;
    }
    this.refreshBoard()
      .then(() => this.$nextTick())
      .finally(() => {
        this.loading = false;
        this.$root.$applicationLoaded();
      });
  },
  methods: {
    refreshBoard(limit) {
      if (!limit) {
        limit = this.limit;
      }

      this.loading = true;
      return this.$leaderboardService.getLeaderboard({
        programId: this.programId,
        spaceId: eXo.env.portal.spaceId || null,
        identityId: eXo.env.portal.profileOwnerIdentityId,
        period: this.selectedPeriod,
        limit,
      })
        .then(data => {
          this.users = data.slice(0, limit);
          this.currentRank = !this.$root.isAnonymous && data.find(user => String(user.identityId) === eXo.env.portal.profileOwnerIdentityId)?.rank;
          this.limit = limit;
        })
        .then(() => this.$nextTick())
        .finally(() => {
          this.loading = false;
          this.selectionChanged = false;
        });
    },
    loadMore() {
      this.refreshBoard(this.limit + this.pageSize);
    },
  },
};
</script>