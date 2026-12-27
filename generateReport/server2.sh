#!/bin/bash
#rewrite catalina.sh
set -x
sed -i '264s\.*\ JAVA_OPTS="$JAVA_OPTS -javaagent:/ebay/cronus/jacocoagent.jar=append=true,includes=com.ebay.cloud.reparo.*,output=tcpserver,port=2014,address=127.0.0.1"\' /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/apache-tomcat/bin/catalina.sh
#start tomcat
chown cronusapp /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/apache-tomcat/webapps/ROOT.war
chgrp app /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/apache-tomcat/webapps/ROOT.war
cd /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/cronus/scripts
./startup
#running case
cd /ebay/cronus
cd /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/apache-tomcat/webapps/ROOT
FOLDER=/${PWD#*/}
HOST="http://$1:8080"
cd -
sleep 10
/ebay/cronus/software/service_nodes/.ENV*/manifests/active/JDK/cronus/scripts/1.8.275_unx/bin/java -jar ./servertest.jar $FOLDER $HOST
/ebay/cronus/software/service_nodes/.ENV*/manifests/active/JDK/cronus/scripts/1.8.275_unx/bin/java -jar ./seleniumtest.jar $FOLDER $HOST

#generate jacoco.exec
cd /ebay/cronus
apt-get install -y ant
ant dump