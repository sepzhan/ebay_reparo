#!/bin/bash

export MAVEN_OPTS="-Xms512m -Xmx3000m -XX:MaxPermSize=512m"
export JVM_OPTS="-Xms512m -Xmx3000m -XX:MaxPermSize=512m"

mvn2 -Dtest=com.ebay.cloud.reparo.jobs.deploysoftware.tasks.InitialTaskTest test

