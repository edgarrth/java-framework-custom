# Bases públicas para Jib. El compilador del Initializr requiere el JDK completo.
FROM azul/zulu-openjdk-alpine:25-jre@sha256:1ab53946e2808c9f4e9cafba116ee54e99f5032e7cf8897d17297b2ff43eed94 AS jre
RUN apk upgrade --no-cache && apk add --no-cache 'busybox>=1.37.0-r32' 'libssl3>=3.5.10-r0' 'libcrypto3>=3.5.10-r0'
USER 65532:65532

FROM azul/zulu-openjdk-alpine:25@sha256:6ded2ff3e20690b4f10196f1400bbd0e5e1b5847caf47759ecf6e2da5f91dca8 AS jdk
RUN apk upgrade --no-cache && apk add --no-cache 'busybox>=1.37.0-r32' 'libssl3>=3.5.10-r0' 'libcrypto3>=3.5.10-r0'
USER 65532:65532
