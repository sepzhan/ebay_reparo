#!/bin/bash
parent_path=$( cd "$(dirname "${BASH_SOURCE[0]}")" ; pwd -P )
SERVER_NAME=$1
#copy server1.sh
scp "$parent_path/server1.sh" root@$SERVER_NAME:/ebay/cronus
#copy server2.sh
scp "$parent_path/server2.sh" root@$SERVER_NAME:/ebay/cronus
scp "$parent_path/build.xml" root@$SERVER_NAME:/ebay/cronus
scp "$parent_path/jacocoagent.jar" root@$SERVER_NAME:/ebay/cronus
scp "$parent_path/jacocoant.jar" root@$SERVER_NAME:/ebay/cronus
apt-get install -y ant
#execute server1.sh
ssh root@$SERVER_NAME "cd /ebay/cronus; chmod +x ./server1.sh; ./server1.sh"
#remove reparo.war
INSTALL_PATH=`ssh root@$SERVER_NAME 'cd /ebay/cronus/software/service_nodes;ls -a|grep ".ENV"'`
echo $INSTALL_PATH
scp "$parent_path/../iceoutput/reparo.war" root@$SERVER_NAME:/ebay/cronus/software/service_nodes/$INSTALL_PATH/manifests/active/reparo/apache-tomcat/webapps/ROOT.war
#execute server2.sh
ssh root@$SERVER_NAME "cd /ebay/cronus; chmod +x ./server2.sh; ./server2.sh $SERVER_NAME"
#remove jacoco.exec
scp root@$SERVER_NAME:/ebay/cronus/jacoco.exec "$parent_path/"
#generate report
cd "$parent_path/report"
ant report

#copy jacoco.exec
#mkdir -p "$parent_path/code_coverage_report"
#scp root@$SERVER_NAME:/ebay/cronus/jacoco.exec "$parent_path/code_coverage_report"
#copy track.log
#scp root@$SERVER_NAME:/ebay/cronus/mylog/logs/track.log /var/lib/jenkins/workspace/reparo-sonar-report/generateReport/code_coverage_report
