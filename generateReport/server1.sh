#!/bin/bash
#stop tomcat
cd /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/cronus/scripts
./shutdown
#delete ROOT and ROOT.war
cd /ebay/cronus/software/service_nodes/.ENV*/manifests/active/reparo/apache-tomcat/webapps/
rm -f ROOT.war
rm -rf ROOT