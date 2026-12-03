import { createRouter, createWebHashHistory } from 'vue-router'

import AppLayout from '@/layouts/AppLayout.vue'
import LoginPage from '@/pages/LoginPage.vue'
import OrganizePage from '@/pages/OrganizePage.vue'
import PendingPage from '@/pages/PendingPage.vue'
import TasksPage from '@/pages/TasksPage.vue'
import SettingsPage from '@/pages/SettingsPage.vue'
import StoppedPage from '@/pages/StoppedPage.vue'

const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    {
      path: '/',
      component: AppLayout,
      children: [
        { path: '', name: 'organize', component: OrganizePage, meta: { fullBleed: true } },
        { path: 'pending', name: 'pending', component: PendingPage },
        { path: 'tasks', name: 'tasks', component: TasksPage },
        { path: 'settings', name: 'settings', component: SettingsPage },
      ],
    },
    { path: '/login', name: 'login', component: LoginPage },
    { path: '/stopped', name: 'stopped', component: StoppedPage },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})

export default router
