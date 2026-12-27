#FROM ubuntu:22.04
#FROM ubuntu:focal-20220826
FROM hub.tess.io/tess/ubuntu-22.04:hardened

ARG USERNAME=user-reparo
ARG USER_UID=70822
ARG USER_GID=71459
ARG CTX_ENV
ENV ENV=${CTX_ENV}
#ENV ENV=reparotess-stg-tessdev
#ENV ENV=tcp

# Create the user
RUN groupadd --gid $USER_GID $USERNAME
RUN useradd --uid $USER_UID --gid $USER_GID -m $USERNAME
RUN chmod 777 /home/${USERNAME}
    #
    # [Optional] Add sudo support. Omit if you don't need to install software after connecting.
    #&& apt-get update \
#RUN apt-get install -y sudo 
#RUN echo $USERNAME ALL=\(root\) NOPASSWD:ALL > /etc/sudoers.d/$USERNAME
#RUN chmod 0440 /etc/sudoers.d/$USERNAME

# ********************************************************
# * Anything else you want to do like clean up goes here *
# ********************************************************

# [Optional] Set the default user. Omit if you want to keep the default as root.
#USER $USERNAME



LABEL maintainer="Carlos Moro <cmoro@deusto.es>"
#ENV TOMCAT_VERSION 7.0.104
ENV TOMCAT_VERSION 9.0.123
#ENV http_proxy den-entbc-001:80
#ENV https_proxy den-entbc-001:80
# Set locales
#RUN apt-get update -y
#RUN apt-get -qq -y install wget
#RUN wget -q -O /etc/apt/sources.list  http://installsvc.vip.ebay.com/packages/EBOSS/repos/latest/ubuntu20.04/sources.list
#RUN printf '%s\n' \
#    'Package: linux-libc-dev' \
#    'Pin: version 5.15.0-186.196' \
#    'Pin-Priority: 1001' \
#    > /etc/apt/preferences.d/linux-libc-dev
RUN rm -rf /var/lib/apt/lists/* \
 && apt-get update \
 && apt-get install -y --no-install-recommends libglib2.0-0 \
 && rm -rf /var/lib/apt/lists/*
RUN apt-get update \
 && apt-get install -y locales \
 && locale-gen en_GB.UTF-8
ENV LANG en_GB.UTF-8
ENV LC_CTYPE en_GB.UTF-8
ENV TZ="Etc/GMT+7"
RUN apt-get install -yq tzdata && \
    ln -fs /usr/share/zoneinfo/Etc/GMT+7 /etc/localtime && \
    dpkg-reconfigure -f noninteractive tzdata

# Fix sh
RUN rm /bin/sh && ln -s /bin/bash /bin/sh

# Install dependencies
RUN apt-get install -y git build-essential curl wget ca-certificates ca-certificates-java zip
#RUN uname -r
#RUN apt-get install -y apt-utils
RUN apt-get -qq -y install telnet
RUN apt-get -qq -y install netcat
RUN apt-get -qq -y install kbtin
RUN apt-get -qq -y install colorized-logs
RUN apt-get -qq -y install libssl-dev
RUN apt-get -qq -y install ipmitool
RUN apt-get -qq -y install redfishtool
RUN apt-get -qq -y install pciutils
RUN apt-get -qq -y install iputils-ping
RUN apt-get -qq -y install tmux
RUN apt-get -qq -y install bsdmainutils
#RUN echo -e '#!'"/bin/bash\n/bin/true" > /var/lib/dpkg/info/srvadmin-hapi.postinst
#RUN apt-get -y install --reinstall linux-generic
# COPY linux-modules-extra-4.4.0-210-generic_4.4.0-210.242_amd64.deb ./
# RUN dpkg -i ./linux-modules-extra-4.4.0-210-generic_4.4.0-210.242_amd64.deb
#RUN apt-get -y install --reinstall linux-image-generic
#RUN apt-get -y install linux-image-4.15.0-163-generic
#RUN apt-get -y install linux-modules-4.15.0-163-generic
#RUN apt-get -y install linux-modules-extra-4.15.0-163-generic
RUN apt-get -y install kmod
RUN apt-get -y install vim
#COPY vim-common_8.1.2269-1ubuntu5.9_all.deb ./
#RUN dpkg -i ./vim-common_8.1.2269-1ubuntu5.9_all.deb
#COPY vim-runtime_8.1.2269-1ubuntu5.9_all.deb ./
#RUN dpkg -i ./vim-runtime_8.1.2269-1ubuntu5.9_all.deb
#COPY vim_8.1.2269-1ubuntu5.9_amd64.deb ./
#RUN dpkg -i ./vim_8.1.2269-1ubuntu5.9_amd64.deb
RUN apt-get -y install zlib1g
RUN apt-get -y install sqlite3

#RUN apt-get -y install systemd
#RUN ls /lib/modules/
#RUN mv /lib/modules/5.0.0-16-generic /lib/modules/4.4.0-210-generic
#RUN modprobe dcdbas 
#RUN modprobe dell_rbu
#RUN apt-get -y install linux-modules-extra-5.4.0-29-generic
#COPY omi-1.6.8-0.ssl_110.ulinux.x64.deb ./
#RUN dpkg -i ./omi-1.6.8-0.ssl_110.ulinux.x64.deb
#COPY srvadmin-hapi_9.5.0_amd64.deb ./
#RUN dpkg -i ./srvadmin-hapi_9.5.0_amd64.deb
#COPY linux-modules-extra-5.0.0-16-generic_5.0.0-16.17_18.04.1_amd64.deb ./
#RUN dpkg -i ./linux-modules-extra-5.0.0-16-generic_5.0.0-16.17_18.04.1_amd64.deb
#RUN ls /
#RUN lsmod |grep dcdbas || true
#RUN lsmod |grep dell_rbu || true
#RUN modinfo dcdbas
#RUN echo 'deb http://linux.dell.com/repo/community/openmanage/930/bionic bionic main' | tee -a /etc/apt/sources.list.d/linux.dell.com.sources.list
#RUN wget https://linux.dell.com/repo/pgp_pubkeys/0x1285491434D8786F.asc
#RUN apt-key add 0x1285491434D8786F.asc
#RUN apt-get update
#RUN apt-get -y install srvadmin-all
RUN apt-get -y install libargtable2-0
RUN apt-get -y install libgnutls30
#RUN apt-get -y install systemd
#COPY systemctl3.py /usr/bin/systemctl
#RUN test -L /bin/systemctl || ln -sf /usr/bin/systemctl /bin/systemctl
COPY srvadmin-hapi_9.4.0_amd64.deb ./
RUN dpkg --unpack ./srvadmin-hapi_9.4.0_amd64.deb
#RUN cat /var/lib/dpkg/info/srvadmin-hapi.postinst
RUN rm -f /var/lib/dpkg/info/srvadmin-hapi.postinst
RUN dpkg --configure srvadmin-hapi
RUN apt-get install -yf
#RUN apt-get -y install python3
#RUN which python
#RUN ls /usr/bin/python*
#RUN cat /etc/rc.d/init.d/instsvcdrv
#RUN systemctl enable instsvcdrv.service
#RUN systemctl start instsvcdrv.service
#RUN cat /etc/rc.d/init.d/instsvcdrv
#RUN service instsvcdrv start
#RUN systemctl start instsvcdrv.service
#RUN dpkg -i ./srvadmin-hapi_9.4.0_amd64.deb
#RUN echo -e '#!'"/bin/bash\n/bin/true" > /var/lib/dpkg/info/srvadmin-hapi.postinst
#RUN cat /var/lib/dpkg/info/srvadmin-hapi.postinst
#RUN dpkg --configure -a
#RUN > /var/lib/dpkg/status
#RUN dpkg -i ./srvadmin-hapi_9.4.0_amd64.deb 
COPY srvadmin-idracadm7_9.4.0_all.deb ./
RUN dpkg --unpack ./srvadmin-idracadm7_9.4.0_all.deb
#RUN cat /var/lib/dpkg/info/srvadmin-idracadm7.postinst
RUN rm -f /var/lib/dpkg/info/srvadmin-idracadm7.postinst
RUN dpkg --configure srvadmin-idracadm7
RUN apt-get install -yf
#RUN service srvadmin-idracadm7 start
#RUN dpkg -i ./srvadmin-idracadm7_9.4.0_all.deb
COPY srvadmin-idracadm8_9.4.0_amd64.deb ./
RUN dpkg --unpack ./srvadmin-idracadm8_9.4.0_amd64.deb
RUN cat /var/lib/dpkg/info/srvadmin-idracadm8.postinst
RUN rm -f /var/lib/dpkg/info/srvadmin-idracadm8.postinst
RUN dpkg --configure srvadmin-idracadm8
RUN apt-get install -yf
#RUN ls /opt/dell/srvadmin/sbin/
RUN chmod +x /opt/dell/srvadmin/sbin/racadm-wrapper-idrac7
#RUN ./opt/dell/srvadmin/sbin/racadm-wrapper-idrac7
RUN ln -sf /opt/dell/srvadmin/sbin/racadm-wrapper-idrac7 /bin/racadm
RUN apt-get install -y unzip
RUN apt-get install -y jq
RUN apt-get -qq -y install mysql-client
RUN apt-get update \
 && apt-get install -y --only-upgrade \
     curl \
     jq \
     libjq1 \
     libcurl4 \
     libcurl3-gnutls \
    libgnutls30 \
    libpng16-16 \
     libnghttp2-14 \
     openssh-client \
     libcap2 \
     libcap2-bin \
     libpam-cap \
     sed \
     vim \
     vim-common \
     vim-runtime \
     xxd \
 && apt-get purge -y \
     gir1.2-packagekitglib-1.0 \
     libpackagekit-glib2-18 \
     packagekit \
     packagekit-tools \
     libpolkit-agent-1-0 \
     libpolkit-gobject-1-0 \
     pkexec \
     policykit-1 \
     polkitd \
 && apt-get autoremove -y \
 && apt-get clean \
 && rm -rf /var/lib/apt/lists/*
COPY sum_2.14.0_Linux_x86_64_20240215.tar.gz /tmp/sum_2.14.0_Linux_x86_64_20240215.tar.gz
RUN tar xfOz /tmp/sum_2.14.0_Linux_x86_64_20240215.tar.gz --wildcards "*/sum" > /usr/bin/sum

#RUN chmod +x /usr/bin/unzip
#RUN ln -sf /usr/bin/unzip /bin/unzip
#RUN /usr/bin/unzip 
#RUN racadm
#RUN ln -sf /opt/dell/srvadmin/sbin/racadm /bin/racadm
#RUN service srvadmin-idracadm8 start
#RUN dpkg -i ./srvadmin-idracadm8_9.4.0_amd64.deb
# RUN git clone https://git.vip.ebay.com/dcts/racadm.git && chmod +x ./racadm/install_racadm_9.4.0.bsh && cd ./racadm && ./install_racadm_9.4.0.bsh
# RUN echo 'deb [trusted=yes] http://linux.dell.com/repo/community/deb/latest /' | tee -a /etc/apt/sources.list.d/linux.dell.com.sources.list
# RUN echo 'deb http://xx.archive.ubuntu.com/ubuntu/ trusty main ' | tee -a /etc/apt/sources.list.d/linux.dell.com.sources.list
# RUN gpg --keyserver hkp://keyserver.ubuntu.com:80 --recv-key 1285491434D8786F
# RUN gpg -a --export 1285491434D8786F | apt-key add -
# RUN apt-get update --allow-unauthenticated
# RUN apt-get -qq -y install libargtable2-0
# RUN wget http://snapshot.debian.org/archive/debian/20110406T213352Z/pool/main/o/openssl098/libssl0.9.8_0.9.8o-7_amd64.deb
# RUN dpkg -i libssl0.9.8_0.9.8o-7_amd64.deb
# RUN apt-get -y install srvadmin-base
# RUN apt-get -y install srvadmin-idrac7
# RUN git clone https://git.vip.ebay.com/dcts/racadm.git
# RUN dpkg -i ./racadm/srvadmin-hapi_9.4.0_amd64.deb
#RUN apt-get -y install kmod
#RUN dpkg -i ./racadm/srvadmin-idracadm7_9.4.0_all.deb
#RUN dpkg -i ./racadm/srvadmin-idracadm8_9.4.0_amd64.deb


# Install OpenJDK 8
##RUN \
##add-apt-repository -y ppa:openjdk-r/ppa && \
##apt-get install -y openjdk-8-jdk wget unzip tar && \
##rm -rf /var/lib/apt/lists/*
COPY openjdk-8-jre-headless_8u472-ga-1~22.04_amd64.deb ./
COPY openjdk-8-jre_8u472-ga-1~22.04_amd64.deb ./
COPY openjdk-8-jdk-headless_8u472-ga-1~22.04_amd64.deb ./
RUN dpkg-deb -x ./openjdk-8-jre-headless_8u472-ga-1~22.04_amd64.deb /
RUN dpkg-deb -x ./openjdk-8-jre_8u472-ga-1~22.04_amd64.deb /
RUN dpkg-deb -x ./openjdk-8-jdk-headless_8u472-ga-1~22.04_amd64.deb /
COPY ebay-root-ca.crt /usr/local/share/ca-certificates/ebay-root-ca.crt
RUN update-ca-certificates \
 && test -f /etc/ssl/certs/java/cacerts \
 && { /usr/lib/jvm/java-8-openjdk-amd64/bin/keytool -delete \
     -alias ebay-root-ca \
     -keystore /etc/ssl/certs/java/cacerts \
     -storepass changeit 2>/dev/null || true; } \
 && /usr/lib/jvm/java-8-openjdk-amd64/bin/keytool -importcert \
     -noprompt \
     -trustcacerts \
     -alias ebay-root-ca \
     -file /usr/local/share/ca-certificates/ebay-root-ca.crt \
     -keystore /etc/ssl/certs/java/cacerts \
     -storepass changeit \
 && /usr/lib/jvm/java-8-openjdk-amd64/bin/keytool -list \
     -alias ebay-root-ca \
     -keystore /etc/ssl/certs/java/cacerts \
     -storepass changeit
##RUN dpkg --unpack ./openjdk-8-jre-headless_*_amd64.deb ./openjdk-8-jre_*_amd64.deb ./openjdk-8-jdk-headless_*_amd64.deb
RUN sed -i s/TLSv1,//g /usr/lib/jvm/java-8-openjdk-amd64/jre/lib/security/java.security
RUN sed -i s/TLSv1.1,//g /usr/lib/jvm/java-8-openjdk-amd64/jre/lib/security/java.security
# Define commonly used JAVA_HOME variable
ENV JAVA_HOME /usr/lib/jvm/java-8-openjdk-amd64/
ENV JAVA_OPTS -server -Xms23g -Xmx23g -XX:+UseG1GC -XX:MaxGCPauseMillis=300 -XX:InitiatingHeapOccupancyPercent=30 -XX:+PrintGCDetails -XX:+PrintGCDateStamps -XX:+PrintTenuringDistribution -Xloggc:/opt/tomcat/logs/gc.log -XX:+UseGCLogFileRotation -XX:NumberOfGCLogFiles=3 -XX:GCLogFileSize=100M -Dorg.apache.tomcat.util.buf.UDecoder.ALLOW_ENCODED_SLASH=true -Dctx.environment=${ENV} -Dhttps.protocols=SSLv3,TLSv1.2 -Djdk.tls.client.protocols=TLSv1.2 -Dlog4j2.formatMsgNoLookups=true
# Get Tomcat
#RUN wget --quiet --no-cookies https://archive.apache.org/dist/tomcat/tomcat-7/v${TOMCAT_VERSION}/bin/apache-tomcat-${TOMCAT_VERSION}.tar.gz -O /tmp/tomcat.tgz 
COPY apache-tomcat-${TOMCAT_VERSION}.tar.gz /tmp/tomcat.tgz
RUN tar xzvf /tmp/tomcat.tgz -C /opt && \
mv /opt/apache-tomcat-${TOMCAT_VERSION} /opt/tomcat && \
rm /tmp/tomcat.tgz && \
rm -rf /opt/tomcat/webapps/examples && \
rm -rf /opt/tomcat/webapps/docs && \
rm -rf /opt/tomcat/webapps/ROOT
#RUN mkdir /opt/tomcat/webapps/ROOT
COPY reparo.war /opt/tomcat/webapps/ROOT.war
COPY reparo.war /opt/ROOT.war
RUN zip -d /opt/tomcat/webapps/ROOT.war 'WEB-INF/lib/tomcat-jdbc-*.jar' 'WEB-INF/lib/tomcat-juli-*.jar' 'WEB-INF/lib/async-http-client-*.jar' 'WEB-INF/lib/netty-3.6.6.Final.jar' 'WEB-INF/lib/mchange-commons-java-0.2*.jar' || true
RUN zip -d /opt/ROOT.war 'WEB-INF/lib/tomcat-jdbc-*.jar' 'WEB-INF/lib/tomcat-juli-*.jar' 'WEB-INF/lib/async-http-client-*.jar' 'WEB-INF/lib/netty-3.6.6.Final.jar' 'WEB-INF/lib/mchange-commons-java-0.2*.jar' || true
#RUN unzip ./ROOT.war -d /opt/tomcat/webapps/ROOT
#RUN ls /opt/tomcat/webapps/ROOT
COPY smcipmitool.zip /opt
RUN unzip /opt/smcipmitool.zip -d /opt/ && rm /opt/smcipmitool.zip
RUN mv /opt/SMCIPMITool_2.27.1_build.221101_bundleJRE_Linux_x64 /opt/smcipmitool
RUN chmod -R 777 /opt/smcipmitool
RUN rm -rf /opt/smcipmitool/.git
ADD ./ipmitool /opt/ipmitool
#ADD ./memcached /opt/memcached
RUN cp -rf /usr/bin/ipmitool /opt/ipmitool/
RUN mkdir /opt/logs
RUN mkdir -p /ebay/config
RUN mkdir -p /opt/tomcat/indexes
#RUN chmod 4755 /bin/ping
RUN setcap cap_net_raw+ep /bin/ping
#RUN setcap cap_net_raw,cap_net_admin+p /bin/ping
#RUN apt-get -y install unzip
#RUN apt-get -y install vim
#RUN mkdir /opt/tomcat/webapps/ROOT
#RUN upzip ROOT.war /opt/tomcat/webapps/ROOT
# Add admin/admin user
# ADD tomcat-users.xml /opt/tomcat/conf/


ENV CATALINA_HOME /opt/tomcat
ENV PATH $PATH:$CATALINA_HOME/bin

EXPOSE 8080
EXPOSE 8009
#VOLUME "/opt/tomcat"
WORKDIR /opt/tomcat
RUN chmod -R 777 /opt/tomcat
RUN sed -i '2s\.*\rm -rf /opt/tomcat/webapps/ROOT; cp /opt/ROOT.war /opt/tomcat/webapps/ROOT.war\' /opt/tomcat/bin/catalina.sh
RUN sed -i '/<Connector port="8080"/,/\/>/ s|/>|maxHttpHeaderSize="65536"\n               maxThreads="300"\n               acceptCount="100"\n               minSpareThreads="50"\n               />|' /opt/tomcat/conf/server.xml
RUN mv /opt/tomcat /opt/tomcat2
RUN mkdir -p /opt/tomcat
RUN printf '#!/bin/sh\nls /opt/tomcat2/bin/*;cp -r /opt/tomcat2/* /opt/tomcat; ls /opt/tomcat/bin/*; /opt/tomcat/bin/catalina.sh run' > /opt/run.sh
RUN chmod 777 /opt/run.sh
# Launch Tomcat
CMD ["/opt/run.sh", "run"]

