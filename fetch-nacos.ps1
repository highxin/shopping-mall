$login = Invoke-RestMethod -Method Post -Uri "http://192.168.100.128:8848/nacos/v1/auth/login" -Body @{ username = "nacos"; password = "nacos" } -TimeoutSec 10
$token = $login.accessToken
Write-Output "login ok, token length: $($token.Length)"
foreach ($id in @("mall-common.yaml", "mall-gateway.yaml", "mall-coupon.yaml", "mall-order.yaml", "mall-user.yaml")) {
  Write-Output "===== [$id] ====="
  try {
    $url = "http://192.168.100.128:8848/nacos/v1/cs/configs?dataId=$id&group=DEFAULT_GROUP&tenant=cloud-mall&accessToken=$token"
    $r = Invoke-RestMethod -Uri $url -TimeoutSec 10
    Write-Output $r
  } catch {
    Write-Output ("ERR: " + $_.Exception.Message)
  }
  Write-Output ""
}