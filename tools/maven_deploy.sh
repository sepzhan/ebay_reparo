#!/bin/bash -ae

# deploys a cronus package to the various maven repositories

###########################################
# argument parsing and validation
###########################################

EXPECTED_ARGS=1

# check the number of args
if [[ $# -ne $EXPECTED_ARGS ]]
then
        echo "Usage: `basename $0` <build version>"
        echo " i.e.: `basename $0` 1.0.30"
        exit -1
fi

echo "Attempting to deploy cronus reparo package build $1..."
echo ""

current_path=`pwd`
bash $current_path/tools/maven_deploy_swift.sh $1