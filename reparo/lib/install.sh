#!/bin/sh
mvn install:install-file -Dfile=spymemcached-2.10.6.jar -DartifactId=spymemcached -DgroupId=net.spy.memcached -Dversion=2.10.6 -Dpackaging=jar -DgeneratePom=true
mvn install:install-file -Dfile=pircbot-1.5.0.jar -DartifactId=pircbot -DgroupId=net.jibble -Dversion=1.5.0 -Dpackaging=jar -DgeneratePom=true
mvn install:install-file -Dfile=quartz-2.1.7.jar -DartifactId=quartz -DgroupId=org.quartz-scheduler -Dversion=2.1.7 -Dpackaging=jar -DgeneratePom=true
mvn install:install-file -Dfile=c3p0-0.9.2.1.jar -DartifactId=c3p0 -DgroupId=com.mchange -Dversion=0.9.2.1 -Dpackaging=jar -DgeneratePom=true
mvn install:install-file -Dfile=mchange-commons-java-0.4.0.jar -DartifactId=mchange-commons -DgroupId=com.mchange -Dversion=0.4.0 -Dpackaging=jar -DgeneratePom=true
mvn install:install-file -Dfile=vijava-5.0.0.jar -DartifactId=vijava -DgroupId=com.cloudbees.thirdparty -Dversion=5.0.0 -Dpackaging=jar -DgeneratePom=true
