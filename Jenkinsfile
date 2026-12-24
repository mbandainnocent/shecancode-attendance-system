// Tests, builds and deploys SheCanCODE Attendance to the DigitalOcean Droplet that runs both APIs.
// Every check is a script in this repository that can also be run by hand.
// Setup and operation: DEPLOYMENT.md in the attendance repository.

// Where a green build goes. Empty host = that environment is switched off.
//   branch  a push to this branch deploys automatically; null = manual only
ENVIRONMENTS = [
  production: [
    branch       : 'main',
    host         : '146.190.179.92',        // the Droplet's reserved IP, e.g. '203.0.113.10'
    user         : 'deploy',
    sshCredential: 'igire-do-ssh',
    appDir       : '/home/deploy/shecancode-attendance-system',
    healthUrl    : 'http://127.0.0.1:8085/actuator/health',
    publicUrl    : 'https://attendance-146-190-179-92.sslip.io/actuator/health',        // e.g. 'https://attendance-203-0-113-10.sslip.io/actuator/health'
  ],
]

pipeline {
  agent any
  parameters {
    choice(name: 'DEPLOY_ENV', choices: ['auto', 'none'] + ENVIRONMENTS.keySet().toList(),
           description: 'auto = by branch, none = test only, or pick an environment')
  }
  options {
    timestamps()
    timeout(time: 45, unit: 'MINUTES')
    disableConcurrentBuilds()
    buildDiscarder(logRotator(numToKeepStr: '30'))
  }
  environment {
    JAVA_HOME = '/usr/lib/jvm/temurin-21-jdk'
    IMAGE = "shecancode-attendance:${env.BUILD_TAG.replaceAll('[^A-Za-z0-9_.-]', '-')}"
  }
  stages {
    stage('Malware scan') {
      // Before Maven: a planted build plugin must be found before it can run.
      steps { sh 'ci/scan-malware.sh' }
    }
    stage('Test') {
      steps { sh 'ci/test.sh' }
      post { always { junit 'target/surefire-reports/TEST-*.xml' } }
    }
    stage('Build image') {
      steps { sh 'docker build -t "$IMAGE" .' }
    }
    stage('Smoke test') {
      steps { sh 'ci/smoke.sh "$IMAGE"' }
      post {
        always { archiveArtifacts artifacts: 'smoke.log', allowEmptyArchive: true }
        // The stipend job runs its end-to-end tests against this image.
        success { script { if (env.BRANCH_NAME == 'main') { sh 'docker tag "$IMAGE" shecancode-attendance:latest' } } }
      }
    }
    stage('Deploy') {
      when { expression { deployTarget() != null } }
      steps {
        script {
          def name = deployTarget()
          def t = ENVIRONMENTS[name]
          withCredentials([sshUserPrivateKey(credentialsId: t.sshCredential, keyFileVariable: 'SSH_KEY')]) {
            int rc = sh(returnStatus: true, script: """
              ssh -i "\$SSH_KEY" -o BatchMode=yes -o StrictHostKeyChecking=accept-new ${t.user}@${t.host} \\
                "APP_DIR='${t.appDir}' SERVICE=attendance-app SEED_TABLE=app_user HEALTH_URL='${t.healthUrl}' PUBLIC_URL='${t.publicUrl}' bash -s -- '${env.GIT_COMMIT}'" \\
                < deploy/deploy-remote.sh
            """)
            def result = [0: 'deployed', 2: 'build failed, the live version was not touched',
                          3: 'unhealthy, rolled back to the previous version',
                          4: 'UNHEALTHY AND NOT ROLLED BACK, needs attention now'][rc] ?: 'stopped before changing anything'
            currentBuild.description = "${name}: ${result}"
            if (rc != 0) { error("Deploy to ${name}: ${result} (exit ${rc})") }
          }
        }
      }
    }
  }
  post {
    failure {
      script {
        if (env.NOTIFY_EMAIL) {
          mail(to: env.NOTIFY_EMAIL, subject: "[SheCanCODE Attendance] build ${env.BUILD_NUMBER} failed",
               body: "${currentBuild.description ?: 'A check failed. Nothing was deployed.'}\n${env.BUILD_URL}")
        }
      }
    }
    cleanup {
      sh 'docker rmi "$IMAGE" > /dev/null 2>&1 || true'
      deleteDir()
    }
  }
}

/** The environment this build deploys to, or null. */
def deployTarget() {
  def choice = params.DEPLOY_ENV ?: 'auto'
  if (choice == 'none' || env.CHANGE_ID) { return null }
  def name = choice == 'auto' ? null : choice
  if (choice == 'auto') {
    for (String e : ENVIRONMENTS.keySet()) {
      if (ENVIRONMENTS[e].branch && ENVIRONMENTS[e].branch == env.BRANCH_NAME) { name = e }
    }
  }
  if (name && !ENVIRONMENTS[name].host) {
    if (choice != 'auto') { error("Environment '${name}' has no host yet. Set it in the Jenkinsfile.") }
    echo "Not deploying: '${name}' has no host yet."
    return null
  }
  return name
}
