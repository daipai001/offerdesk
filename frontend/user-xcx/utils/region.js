/** 把微信 region picker 的省/市/区数组转成后端使用的城市名。 */
function cityNameOfRegion(region) {
  const values = Array.isArray(region) ? region : []
  const raw = values[1] || values[0] || ''
  return String(raw).replace(/市$/, '').trim()
}

module.exports = { cityNameOfRegion }
