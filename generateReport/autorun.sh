#!/bin/bash
set -x
runcc () {
	cp /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/generateReport/* /ebay/cronus
	#stop tomcat
	cd /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/cronus/scripts
	./shutdown
	#rewrite catalina.sh
	sed -i '264s\.*\ JAVA_OPTS="$JAVA_OPTS -javaagent:/ebay/cronus/jacocoagent.jar=append=true,includes=com.ebay.cloud.reparo.*,output=tcpserver,port=2014,address=127.0.0.1"\' /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/apache-tomcat/bin/catalina.sh
	#start tomcat
	cd /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/cronus/scripts
	./startup
	#running case
	cd /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/apache-tomcat/webapps/ROOT
	HOSTNAME=`hostname -f`
	FOLDER=/${PWD#*/}
	HOST="http://$HOSTNAME:8080"
	cd /ebay/cronus/
	sleep 10
	/ebay/cronus/software/service_nodes/.ENV*/manifests/active/JDK/cronus/scripts/1.8.275_unx/bin/java -jar ./servertest.jar $FOLDER $HOST $1 $2 $3
	/ebay/cronus/software/service_nodes/.ENV*/manifests/active/JDK/cronus/scripts/1.8.275_unx/bin/java -jar ./seleniumtest.jar $FOLDER $HOST

	#generate jacoco.exec
	cd /ebay/cronus
	apt-get install -y ant
	ant dump
	cp ./jacoco.exec /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/apache-tomcat/webapps/ROOT
	chown cronusapp:app /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/apache-tomcat/webapps/ROOT/jacoco.exec
	echo "all done." 
}

runcc $1 $2 $3 > ../apache-tomcat/webapps/ROOT/ccresult.txt 2>&1

