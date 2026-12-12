local_resource(
    'auth-jar',
    'bash ./gradlew bootJar',
    deps=['build.gradle.kts', 'settings.gradle.kts', 'gradle', 'gradlew', 'src/main'],
    labels=['auth'],
)
docker_build('shiftify/auth', '.', only=['Dockerfile', 'build/libs/auth-0.1.0-SNAPSHOT.jar'])
k8s_yaml(helm('helm/auth', name='auth', namespace='shiftify-dev', values=['helm/auth/values-dev.yaml']))
k8s_resource(
    'auth',
    labels=['auth'],
    resource_deps=['auth-jar', 'realm-shiftify-dev', 'kafka'],
)
