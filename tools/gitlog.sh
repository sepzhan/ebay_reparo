#!/bin/bash -ae

# Generate a git log report

###########################################
# argument parsing and validation
###########################################

EXPECTED_ARGS=2

# check the number of args
if [[ $# -ne $EXPECTED_ARGS ]]
then
    echo "Usage: `basename $0` <outputdir> <outputfile>"
    exit -1
fi

OUTDIR=$(echo $1 | sed -e 's/\/$//')
OUTFILE=$(echo $2 | sed -e 's/\/$//')
if [ -d $OUTDIR ]
then
    echo "Attempting to create cronus reparo package build $1..."
    git log -200 --pretty=format:"%h: %ad : %an : %s" > $OUTDIR/$OUTFILE
    echo "GIT log generated."
fi

