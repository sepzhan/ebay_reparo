#!/bin/bash -ae

# make_cronus.sh
#
# Creates a cronus package and creates a prop file
# Both the .cronus file and .cronus.prop file must be uploaded to
# an HTTP server that is accessible to the StateHub and agent instances
# running on the servers to be deployed to.  The Agents will pull the
# .cronus file from the HTTP download server and compare the MD5 with
# the .cronus.prop file before unpackaging.
#
# Expected directory structure on which this file operates:
#
#    $> cronus/<scripts & configurations>
#    $> reparo/iceoutput/reparo.war
#    $> apache-tomcat
#    $> memcached
#
# The cronus.prop file found at cronus/cronus.prop is expected to be of the
# following format/layout so that the appropriate values can be configured:
#
#    {
#        "name":"[[[name]]]",
#        "md5":"[[[md5]]]",
#        "description":"reparo package",
#        "long description":"reparo package that contains apache-tomcat 6 and the reparo war",
#        "size":[[[size]]],
#        "contact":"tsambar@ebay.com"
#    }

###########################################
# function to clean up and exit
###########################################

function clean {
    rm -rf $DEPLOY
}

function quit {
    clean
    exit -1
}

###########################################
# argument parsing and validation
###########################################

EXPECTED_ARGS=1

# check the number of args
if [[ $# -ne $EXPECTED_ARGS ]]
then
        echo "Usage: `basename $0` <build version>"
        exit -1
fi

echo "Attempting to create cronus reparo package build $1..."
echo ""

BUILD=$(echo $1 | sed -e 's/\/$//')

DEPLOY="deploy"
DEPLOY_CONFIG="deploy_config"
PKG_NAME="reparo"
CRONUS_NAME="reparo-$BUILD.ubuntu.cronus"
CRONUS_FILE="iceoutput/$CRONUS_NAME"
CRONUS_PROP="iceoutput/reparo-$BUILD.ubuntu.cronus.prop"
CRONUS_SRC="cronus"
CRONUS_TARGET="$DEPLOY/cronus"
PROP_FILE="$DEPLOY/cronus/cronus.prop"
WAR_SOURCE_FILE="iceoutput/reparo.war"
WAR_TARGET_FILE="$DEPLOY/reparo.war"
TOMCAT_SRC="apache-tomcat"
TOMCAT_TARGET="$DEPLOY/apache-tomcat"
MEMCACHE_SRC="memcached"
MEMCACHE_TARGET="$DEPLOY/memcached"
IPMITOOL_SRC="ipmitool"
IPMITOOL_TARGET="$DEPLOY/ipmitool"
CCREPORT_SRC="generateReport"
CCREPORT_TARGET="$DEPLOY/generateReport"
DOCKERBUILD_SRC="dockerbuild"
DOCKERBUILD_TARGET="$DEPLOY/dockerbuild"
####################################################
# remove the old packages
####################################################

clean
mkdir $DEPLOY

# move the cronus prop
cp -r $CRONUS_SRC $CRONUS_TARGET || {
    echo "Unable to copy $CRONUS_SRC $CRONUS_TARGET"
    quit
}

chmod +x $CRONUS_TARGET/scripts/*

# move the tomcat
cp -r $TOMCAT_SRC $TOMCAT_TARGET || {
    echo "Unable to copy $TOMCAT_SRC $TOMCAT_TARGET"
    quit
}

# move the memcached
cp -r $MEMCACHE_SRC $MEMCACHE_TARGET || {
    echo "Unable to copy $MEMCACHE_SRC $MEMCACHE_TARGET"
    quit
}

# move the ipmitool
cp -r $IPMITOOL_SRC $IPMITOOL_TARGET || {
    echo "Unable to copy $IPMITOOL_SRC $IPMITOOL_TARGET"
    quit
}

# move the ccreport
cp -r $CCREPORT_SRC $CCREPORT_TARGET || {
    echo "Unable to copy $CCREPORT_SRC $CCREPORT_TARGET"
    quit
}

# move the tool binary
unzip $DOCKERBUILD_SRC/smcipmitool.zip -d $DEPLOY || {
    echo "Unable to unzip $DOCKERBUILD_SRC/smcipmitool.zip $DOCKERBUILD_TARGET"
    quit
}
chmod -R 777 $DEPLOY/smcipmitool
rm -rf $DEPLOY/smcipmitool/.git

if [[ ! -r $PROP_FILE ]]; then
    echo "Error: unable to find $PROP_FILE"
    exit -1    
fi

for key in 'description' 'contact'
do
    grep "\"$key\":" $PROP_FILE > /dev/null || {
        echo "Error: Unable to find $key in $PROP_FILE"
        exit -1
    }
done

for key in 'name' 'md5' 'size'
do
    grep "\"$key\":" $PROP_FILE | grep "\[\[\[$key\]\]\]" > /dev/null || {
        echo "Error: Unable to find variable ($key) in $PROP_FILE"
        exit -1
    }
done

####################################################
# build application
####################################################

echo "Using $WAR_SOURCE_FILE"

if [[ ! -r $WAR_SOURCE_FILE ]]; then
    echo "Error: file $WAR_SOURCE_FILE is not found"
    exit -1
fi

####################################################
# copy resources in package directory
####################################################

echo 'Copying resources in package directory'
cp $WAR_SOURCE_FILE $WAR_TARGET_FILE

####################################################
# create the cronus package
####################################################

if [[ $(uname) == 'Darwin' ]]; then
    TAR=gtar
else
    TAR=tar
fi

echo "Creating $CRONUS_FILE..."
echo "$TAR -h --preserve-permissions -czf $CRONUS_FILE --directory $DEPLOY $(ls -A $DEPLOY)"
$TAR -h --preserve-permissions -czf $CRONUS_FILE --directory $DEPLOY $(ls -A $DEPLOY) || {
    echo "Error: Did not successfully tar the file ($CRONUS_FILE)"
    quit
}

#########################################
# create the prop file
#########################################

echo ""
echo "Creating $CRONUS_PROP..."
echo ""

# change the parameters
if [[ $(uname) == 'Darwin' ]]; then
    SIZE=$(stat -f '%z' $CRONUS_FILE)
else
    SIZE=$(du -b $CRONUS_FILE | cut -f 1)
fi
if [[ $(uname) == 'Darwin' ]]; then
    MD5=$(md5 -r $CRONUS_FILE | cut -d " " -f 1)
else
    MD5=$(md5sum $CRONUS_FILE | cut -d " " -f 1)
fi

sed -e "s/\[\[\[size\]\]\]/$SIZE/" $PROP_FILE > iceoutput/prop.tmp || {
    echo "Unable to replace size in $PROP_FILE"
    quit
}
mv iceoutput/prop.tmp $PROP_FILE

sed -e "s/\[\[\[name\]\]\]/$CRONUS_NAME/" $PROP_FILE > iceoutput/prop.tmp || {
    echo "Unable to replace name in $PROP_FILE"
    quit
}
mv iceoutput/prop.tmp $PROP_FILE

sed -e "s/\[\[\[md5\]\]\]/$MD5/" $PROP_FILE > $CRONUS_PROP || {
    echo "Unable to replace name in $PROP_FILE"
    quit
}

echo "Created $CRONUS_PROP..."

echo ""
echo "Finished."

