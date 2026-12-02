#!/bin/bash
# Defaults de seguridad de los lanzadores de JAR, iguales a los del parent de servicios/Jib.
# El verificador de Axiz comprueba los valores efectivos, incluidas sobrescrituras del proceso.
readonly -a AXIZ_SAFE_JVM_FLAGS=(
  -XX:+DisableAttachMechanism
  -XX:-HeapDumpOnOutOfMemoryError
  -XX:-CreateCoredumpOnCrash
  -XX:-HeapDumpBeforeFullGC
  -XX:-HeapDumpAfterFullGC
  -XX:-ManagementServer
)
