# 轻旅原创视觉素材库

所有插画均为本次编写的可编辑 SVG 源矢量，320×150 viewBox / 640×300 默认输出；采用曲线、分层背景、渐变、细节线条，不依赖外部字体、网络或照片。图标 32×32，1.9 线宽、圆角端点，显示 20/24，点击区独立达到 44。插画非实景照片，真实照片槽优先业务数据。不要从整页 SVG 截取素材。

## 插画

| 预览 | 文件 / 用途 | 使用页面 |
|---|---|---|
| ![江南水巷](illustrations/jiangnan.svg) | [jiangnan.svg](illustrations/jiangnan.svg) · 江南主题头图、古城与水乡兜底 | 01、02、04、06、07、08、09、15、16、16、29 |
| ![金陵古城](illustrations/nanjing.svg) | [nanjing.svg](illustrations/nanjing.svg) · 南京、古都、历史景点 | 06、08、09、12、12、12、13、13、14、14、15、21、21、21、22、29、30、33、35、41、43、46、46、47、47、47 |
| ![苏州园林](illustrations/suzhou.svg) | [suzhou.svg](illustrations/suzhou.svg) · 苏州园林、江南园林 | 06、08、09、10、16、29、30 |
| ![上海天际线](illustrations/shanghai.svg) | [shanghai.svg](illustrations/shanghai.svg) · 上海、都市主题 | 06、07、08、09、14、16、29、41、43 |
| ![高铁漫游](illustrations/train.svg) | [train.svg](illustrations/train.svg) · 高铁方案票券、行前清单、规划进度 | 03、04、11、16、28 |
| ![云端飞行](illustrations/plane.svg) | [plane.svg](illustrations/plane.svg) · 飞机方案票券、语音、异常 | 04、23、44 |
| ![竹林熊猫](illustrations/panda.svg) | [panda.svg](illustrations/panda.svg) · 成都、自然与亲子旅行 | 07、15、16 |
| ![旅行美食](illustrations/food.svg) | [food.svg](illustrations/food.svg) · 餐饮时间轴、室内美食备选 | 12、16、21、21、33、38 |
| ![旅途小住](illustrations/hotel.svg) | [hotel.svg](illustrations/hotel.svg) · 住宿片区与酒店候选 | 10 |
| ![一起出发](illustrations/journey.svg) | [journey.svg](illustrations/journey.svg) · 共享、旅行身份、账本与旅行纪念 | 17、18、39、41 |
| ![沿途自驾](illustrations/road.svg) | [road.svg](illustrations/road.svg) · 自驾路线头图 | 42 |
| ![人文博物馆](illustrations/museum.svg) | [museum.svg](illustrations/museum.svg) · 博物馆、室内景点 | 13、33、38 |

## 功能图标

| 图标 | 文件 | 用途 |
|---|---|---|
| ![高铁](icons/train.svg) | [train.svg](icons/train.svg) | 高铁 |
| ![飞机](icons/plane.svg) | [plane.svg](icons/plane.svg) | 飞机 |
| ![住宿](icons/bed.svg) | [bed.svg](icons/bed.svg) | 住宿 |
| ![餐饮](icons/food.svg) | [food.svg](icons/food.svg) | 餐饮 |
| ![地点](icons/pin.svg) | [pin.svg](icons/pin.svg) | 地点 |
| ![拍照](icons/camera.svg) | [camera.svg](icons/camera.svg) | 拍照 |
| ![账本](icons/wallet.svg) | [wallet.svg](icons/wallet.svg) | 账本 |
| ![清单](icons/list.svg) | [list.svg](icons/list.svg) | 清单 |
| ![同行](icons/share.svg) | [share.svg](icons/share.svg) | 同行 |
| ![AI](icons/spark.svg) | [spark.svg](icons/spark.svg) | AI |
| ![语音](icons/mic.svg) | [mic.svg](icons/mic.svg) | 语音 |
| ![导航](icons/nav.svg) | [nav.svg](icons/nav.svg) | 导航 |
| ![自驾](icons/car.svg) | [car.svg](icons/car.svg) | 自驾 |
| ![离线](icons/cloud.svg) | [cloud.svg](icons/cloud.svg) | 离线 |
| ![锁定](icons/lock.svg) | [lock.svg](icons/lock.svg) | 锁定 |
| ![完成](icons/check.svg) | [check.svg](icons/check.svg) | 完成 |

## 使用约束

SwiftUI：SVG 可导入支持矢量的 Asset Catalog 或转成独立 PDF，按 aspectRatio(contentMode: .fill) 裁切，必要时用独立 PNG 回退；禁止拉伸和使用整页 SVG。H5 使用独立 SVG + object-fit:cover。原稿每个素材槽已经替换为同一素材的内嵌矢量，并保留原构图位置。图标用于相应功能，普通导航图标仍可复用系统封装。逐页对应表见 [布局总则](../LAYOUT_GUIDE.md)。
