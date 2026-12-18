<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import zhCN from 'ant-design-vue/es/locale/zh_CN'
import dayjs from 'dayjs'
import 'dayjs/locale/zh-cn'
import VbenLayout from '@/layouts/VbenLayout.vue'
import { loadSystemDicts } from '@/lib/dict'

dayjs.locale('zh-cn')

const route = useRoute()
const isPublic = computed(() => Boolean(route.meta.public))

const themeConfig = {
  token: {
    colorPrimary: '#1677ff',
    borderRadius: 6,
    fontSize: 13
  }
}

onMounted(() => {
  loadSystemDicts()
})
</script>

<template>
  <a-config-provider :locale="zhCN" :theme="themeConfig">
    <router-view v-if="isPublic" />
    <VbenLayout v-else />
  </a-config-provider>
</template>
