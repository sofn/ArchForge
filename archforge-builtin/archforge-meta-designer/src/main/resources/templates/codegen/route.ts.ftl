export default {
  path: "/${tableCode}",
  redirect: "/${tableCode}/index",
  meta: {
    icon: "ri/table-line",
    title: "${tableNameJs}",
    rank: ${moduleCode?c}
  },
  children: [
    {
      path: "/${tableCode}/index",
      name: "${className}",
      component: () => import("@/views/${tableCode}/index.vue"),
      meta: {
        title: "${tableNameJs}"
      }
    }
  ]
} satisfies RouteConfigsTable;
