#!/bin/bash
# clean /opt/openstack/ old packages
rm -f /opt/openstack/*.tar.gz

for i in /opt/openstack/*
do
    count=`ls $i | wc -w`
    while [[ $count -gt 3 ]]
    do
        dir=`ls -tr $i | head -1`
        rm -rf $i/$dir
        count=`ls $i | wc -w`
    done
done

echo "All cleaned up"
