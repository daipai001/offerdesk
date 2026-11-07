<template>
  <el-drawer
    v-model="open"
    direction="rtl"
    size="520px"
    :with-header="false"
    destroy-on-close
    class="admin-drawer"
  >
    <div class="admin-drawer-head">
      <div>
        <h2>{{ title }}</h2>
        <small v-if="subtitle" class="mono">{{ subtitle }}</small>
      </div>
      <el-button text @click="close">关闭</el-button>
    </div>
    <div class="admin-drawer-body">
      <slot />
    </div>
  </el-drawer>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  title: { type: String, default: '' },
  subtitle: { type: String, default: '' }
})
const emit = defineEmits(['update:modelValue', 'close'])

const open = computed({
  get: () => props.modelValue,
  set: (value) => emit('update:modelValue', value)
})

function close() {
  emit('update:modelValue', false)
  emit('close')
}
</script>

<style scoped>
.admin-drawer-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding: 20px 22px 14px;
  border-bottom: 1px solid var(--border);
}

.admin-drawer-head h2 {
  margin: 0;
  font-size: 20px;
}

.admin-drawer-head small {
  display: block;
  margin-top: 4px;
  color: var(--muted);
  font-size: 12px;
}

.admin-drawer-body {
  height: calc(100vh - 82px);
  padding: 18px 22px 28px;
  overflow-y: auto;
  box-sizing: border-box;
}

:deep(.el-drawer__body) {
  padding: 0;
  overflow: hidden;
}
</style>
