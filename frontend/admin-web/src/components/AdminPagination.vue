<template>
  <div class="admin-pagination">
    <el-pagination
      background
      :current-page="page"
      :page-size="pageSize"
      :page-sizes="pageSizes"
      :total="total"
      layout="total, sizes, prev, pager, next"
      @update:current-page="onPageChange"
      @update:page-size="onSizeChange"
    />
  </div>
</template>

<script setup>
const props = defineProps({
  total: { type: Number, default: 0 },
  page: { type: Number, default: 1 },
  pageSize: { type: Number, default: 20 },
  pageSizes: { type: Array, default: () => [20, 50, 100] }
})
const emit = defineEmits(['change', 'size-change'])

function onPageChange(page) {
  emit('change', page)
}

function onSizeChange(size) {
  emit('size-change', size)
}
</script>

<style scoped>
.admin-pagination {
  display: flex;
  justify-content: center;
  margin-top: 18px;
  padding: 2px 0;
}

.admin-pagination :deep(.el-pagination) {
  flex-wrap: wrap;
  justify-content: center;
  row-gap: 8px;
}
</style>
