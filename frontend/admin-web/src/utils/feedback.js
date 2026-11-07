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

/**
 * 统一的输入确认框；返回输入值，用户取消时返回 null。
 * inputValidator 返回 true 表示通过，返回字符串表示错误提示。
 */
export async function promptAction(message, title = '请输入', { inputType = 'text', inputPlaceholder = '', inputValidator } = {}) {
  try {
    const { value } = await ElMessageBox.prompt(message, title, {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      inputType,
      inputPlaceholder,
      inputValidator,
      closeOnClickModal: false
    })
    return value
  } catch {
    return null
  }
}
