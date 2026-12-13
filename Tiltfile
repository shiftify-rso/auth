# -*- mode: Python -*-
# auth in the local kind cluster. Loaded by infra's Tiltfile:
#   cd ../../infra && make up PROFILE=all SERVICES="staff auth"
# Paths below are relative to this file's folder.
local_resource('auth-jar', 'bash ./gradlew bootJar',
               deps=['build.gradle.kts', 'settings.gradle.kts', 'gradle', 'gradlew', 'src/main'],
               labels=['auth'], allow_parallel=True)
docker_build('shiftify/auth', '.', target='dev', only=['Dockerfile', 'build/libs/auth-0.1.0-SNAPSHOT.jar'])

k8s_yaml(helm('chart', name='auth', namespace='shiftify-dev', values=['chart/values-dev.yaml']))
k8s_resource('auth', labels=['auth'], resource_deps=['auth-jar', 'realm-shiftify-dev', 'kafka', 'mailpit'])
