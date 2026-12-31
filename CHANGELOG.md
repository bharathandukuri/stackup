# Changelog

## [0.9.0](https://github.com/bharathandukuri/stackup/compare/v0.8.0...v0.9.0) (2026-12-31)


### Features

* **attempts:** add admin monitoring, results export and load testing ([#34](https://github.com/bharathandukuri/stackup/issues/34)) ([4563387](https://github.com/bharathandukuri/stackup/commit/4563387f91b5afb5bc7cec795ade7fcb4ad553cdb673f8b6bc6829d922d6fa38))

## [0.8.0](https://github.com/bharathandukuri/stackup/compare/v0.7.0...v0.8.0) (2026-12-31)


### Features

* add candidate invitations and assessment attempts ([#32](https://github.com/bharathandukuri/stackup/issues/32)) ([9859fa3](https://github.com/bharathandukuri/stackup/commit/9859fa3d376fad8047da2ff8a0a772ee9528bdfcf14cf06b8eac0c73a3f96a91))

## [0.7.0](https://github.com/bharathandukuri/stackup/compare/v0.6.0...v0.7.0) (2026-12-30)


### Features

* add assessment authoring and publishing ([#30](https://github.com/bharathandukuri/stackup/issues/30)) ([676a489](https://github.com/bharathandukuri/stackup/commit/676a4892e5ef6fc4da70c07102299e8c8b2ce7bd8acc04d3fde363119b9bfe0e))

## [0.6.0](https://github.com/bharathandukuri/stackup/compare/v0.5.1...v0.6.0) (2026-12-30)


### Features

* **web:** add assessment publishing and read-only view ([#28](https://github.com/bharathandukuri/stackup/issues/28)) ([ddded79](https://github.com/bharathandukuri/stackup/commit/ddded7901314edbecbe9b143a86edeb5a70e38a2044f16bca2963811a28d4cad))

## [0.5.1](https://github.com/bharathandukuri/stackup/compare/v0.5.0...v0.5.1) (2026-12-29)


### Bug Fixes

* **deps:** bump embedded Tomcat to 11.0.29 for CVE-2026-118028 ([#26](https://github.com/bharathandukuri/stackup/issues/26)) ([22cd431](https://github.com/bharathandukuri/stackup/commit/22cd43105a659be93fa8bfa37620a82c90dab4acebb9ff6d70e6697b67259d22))

## [0.5.0](https://github.com/bharathandukuri/stackup/compare/v0.4.0...v0.5.0) (2026-12-29)


### Features

* **mcq:** topics, MCQ bank, markdown editor, and media storage ([#24](https://github.com/bharathandukuri/stackup/issues/24)) ([21ea4b7](https://github.com/bharathandukuri/stackup/commit/21ea4b7d26be9f1f7530cbf11cf4b9d11664087d3058da267afa61ef1265d612))

## [0.4.0](https://github.com/bharathandukuri/stackup/compare/v0.3.2...v0.4.0) (2026-12-21)


### Features

* **auth:** add adaptive login CAPTCHA, honeypots, and lazy resend verification ([#22](https://github.com/bharathandukuri/stackup/issues/22)) ([b432fc9](https://github.com/bharathandukuri/stackup/commit/b432fc9599879886f05daaee909a75243f1ffcd08352daa6b85d1e606d691e6c))

## [0.3.2](https://github.com/bharathandukuri/stackup/compare/v0.3.1...v0.3.2) (2026-12-21)


### Bug Fixes

* **deploy:** run ec2-deploy via bash with env checks and failure logs ([#20](https://github.com/bharathandukuri/stackup/issues/20)) ([a67b03a](https://github.com/bharathandukuri/stackup/commit/a67b03a16996d1273cdcc5f37e700a643447d92d2491622972faa697d4f06b78))

## [0.3.1](https://github.com/bharathandukuri/stackup/compare/v0.3.0...v0.3.1) (2026-12-21)


### Bug Fixes

* **ci:** make ec2-deploy.sh POSIX sh compatible for AWS SSM ([#18](https://github.com/bharathandukuri/stackup/issues/18)) ([1195241](https://github.com/bharathandukuri/stackup/commit/119524125b21386219fbc61f83b93ce47072e68f01ef35b0684eab3c7b34f571))

## [0.3.0](https://github.com/bharathandukuri/stackup/compare/v0.2.2...v0.3.0) (2026-12-21)


### Features

* implement auth flows, rate limiting, email verification, admin users console, and Turnstile protection ([#16](https://github.com/bharathandukuri/stackup/issues/16)) ([ca273ac](https://github.com/bharathandukuri/stackup/commit/ca273ac1a1e288ee9dcb19bc001f18e6ab773c18bfcb356f1b3b6d26dbd76918))

## [0.2.2](https://github.com/bharathandukuri/stackup/compare/v0.2.1...v0.2.2) (2026-12-19)


### Bug Fixes

* **assessment-service:** upgrade Alpine packages in runtime image ([#13](https://github.com/bharathandukuri/stackup/issues/13)) ([dd5ca6d](https://github.com/bharathandukuri/stackup/commit/dd5ca6d542af30a9160bcc51b82546381f9a463abdea9b7af727c2b318f598c0))

## [0.2.1](https://github.com/bharathandukuri/stackup/compare/v0.2.0...v0.2.1) (2026-12-19)


### Bug Fixes

* probe Caddy port 80 and move deploy scripts to Taskfile ([#10](https://github.com/bharathandukuri/stackup/issues/10)) ([0c52cc2](https://github.com/bharathandukuri/stackup/commit/0c52cc2f419a88d013bd493c2159c503a9bde7525cc62f39c8a48b43f719fa44))

## [0.2.0](https://github.com/bharathandukuri/stackup/compare/v0.1.0...v0.2.0) (2026-12-19)


### Features

* add production Docker Compose, Spring profiles, and Flyway ([9aa38a4](https://github.com/bharathandukuri/stackup/commit/9aa38a499674a9f9fd2fd6d7cfccc1e0da74d95ed5e9b423be4ed88cdbef0893))
* scaffold services and local development setup ([5db3230](https://github.com/bharathandukuri/stackup/commit/5db3230efb2a3215357128d7157489b023900f78052654fb2142b2d8ca860d45))
