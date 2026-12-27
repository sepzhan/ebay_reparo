#!/bin/sh

export JVM_OPTS="-Xms512m -Xmx3000m -XX:MaxPermSize=512m"

if [ "$1" == "offline" ]; then
    offline="-o"
else
    offline=
fi
mvn $offline -e install -Dcom.ebay.build.branch=master -Dcom.ebay.build.id=1.0.1 -Dcom.ebay.build.tag=LocalBuild -Dcom.ebay.build.args="-rootDirectory / -deliverable reparo -pooltype prod -calPoolName reparo -dbenv prod -train e000 -enableV3Deploy -buildid 1.0.1" -Dmaven.test.skip=true -Penv-prod
