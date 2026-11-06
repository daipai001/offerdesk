/** 把微信 region picker 的省/市/区数组转成用于展示的完整地区名。 */
function regionTextOf(region) {
  const values = Array.isArray(region) ? region : []
  return values
    .map(item => String(item || '').trim())
    .filter(Boolean)
    .join(' ')
}

module.exports = { regionTextOf }
