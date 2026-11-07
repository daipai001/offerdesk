import { ElMessage, ElMessageBox } from 'element-plus'

/** 统一的危险操作确认；返回 true 表示用户确认。 */
export async function confirmAction(message, title = '确认操作', type = 'warning') {
  try {
    await ElMessageBox.confirm(message, title, {
      type,
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      closeOnClickModal: false
    })
    return true
  } catch {
    return false
  }
}

export function notifySuccess(message) {
  ElMessage.success(message)
}

export function notifyInfo(message) {
  ElMessage.info(message)
}

export function notifyWarning(message) {
  ElMessage.warning(message)
}
