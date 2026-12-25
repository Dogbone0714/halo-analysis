import { definePlugin } from '@halo-dev/ui-shared'
import { markRaw } from 'vue'
import AnalysisIcon from './AnalysisIcon.vue'

export default definePlugin({
  routes: [
    {
      parentName: 'Root',
      route: {
        path: '/blog-analysis',
        name: 'BlogAnalysis',
        component: () => import('./AnalysisView.vue'),
        meta: {
          title: '部落格分析',
          searchable: true,
          permissions: ['plugin:blog-analysis:view'],
          menu: {
            name: '部落格分析',
            group: 'content',
            icon: markRaw(AnalysisIcon),
            priority: 50,
          },
        },
      },
    },
  ],
})
