# BrokerChain 标准 NFT 合约

`BrokerchainNFT` 使用 OpenZeppelin ERC-1155。每次铸造创建一个新的作品 ID，同一 ID 可以发行一份或多份。铸造参数 `metadataURI` 指向 ERC-1155 元数据 JSON，作品名称和图片由 JSON 提供。钱包可以使用 ERC-1155 接口查询余额、授权和转账。

`BrokerchainNFTMarket` 在部署时绑定该 NFT 合约地址。卖家授权后可以上架份额，市场托管挂单中的份额。买家按单价乘以份数支付，部分成交后可以继续购买，卖家也可以撤回剩余份额。成交金额记入卖家余额，卖家调用 `withdrawProceeds` 提取。当前版本的铸造和交易不收平台费或版税，网络 Gas 由链结算。

## 本地构建和测试

需要 Node.js、pnpm 和 Foundry Anvil。在本目录运行以下命令。

```sh
pnpm install --frozen-lockfile
pnpm build
pnpm test
```

构建产物位于 `build/`，包括 ABI、部署字节码和运行字节码。构建使用 Solidity 0.8.26，目标 EVM 版本为 Paris。测试会启动并关闭自己的本地 Anvil 实例。若 Anvil 不在 PATH 中，可通过 `ANVIL_BIN` 指定可执行文件。

## Wallet 默认网络

Release 版和默认 Debug 版使用 BrokerChain 学术测试网（链 ID 1051）。市场合约为 `0x902add2169A33821459CA6eF668cB8D034a14eFd`，部署区块为 `286987`。Wallet 从市场的 `collection()` 读取 ERC-1155 合约地址，当前为 `0x7427F5b17D8ceC693a8c42d181EeA781A626e704`。网络与市场配置见 `app/src/main/java/com/example/brokerfi/core/config/ChainConfig.java`。

测试网铸造会将名称和压缩后的 JPEG 缩略图写入链上元数据。请只使用可公开的图片。以下本地演示参数仅影响 Debug 版。

## Android 模拟器联调

1. 在本目录运行 `pnpm demo`。脚本会启动链 ID 为 `31337` 的全新 Anvil、部署两份合约、启动本地元数据服务，并生成两个测试账户。保持该命令运行。需要时通过 `ANVIL_BIN` 指定 Anvil 的路径。
2. 复制脚本输出的 `-PlocalNftContract=市场合约地址`，在 Wallet 仓库根目录用 `bash gradlew :app:assembleDebug -PlocalNftContract=市场合约地址` 构建调试版。用 Android Studio 将此调试版安装到专用模拟器，在 Wallet 导入脚本打印的临时目录中 `test-accounts.json` 的两个测试账户。
3. 在账户 1 用一张小图铸造 10 份，向账户 2 转 2 份。账户 1 授权市场并以每份 0.25 BKC 上架 6 份。账户 2 买入 2 份。账户 1 撤回剩余 4 份、提取 0.5 BKC。最终账户 1 持有 6 份，账户 2 持有 4 份，挂单和待提现余额均为零。

模拟器通过 `10.0.2.2:48547` 访问本机节点，通过 `10.0.2.2:48548` 访问调试版图片和元数据服务。演示铸造在链上登记简短的 JSON URI，作品名和 JPEG 保存在脚本创建的临时目录。持仓同时兼容之前演示铸造的内联 JSON。元数据读取失败时以作品 ID 显示，图片读取失败时使用占位图，两种情况下都保留链上份额。

## Wallet 接口

- 资产列表可从 `TransferSingle` 和 `TransferBatch` 事件发现作品 ID，再用 `balanceOfBatch` 和 `uri` 读取当前持仓和元数据。
- 挂单可从 `Listed`、`Purchased`、`Cancelled` 事件索引，并通过 `listings` 核对当前状态。
- 首次上架前检查 `isApprovedForAll`，购买时按当前挂单金额构造交易，卖家余额从 `proceeds` 查询。

份额及挂单使用新合约自己的 ID。若旧合约有需要保留的资产，需先核实历史持仓并决定迁移方式。
