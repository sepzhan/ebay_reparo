package com.ebay.cloud.reparo.index;

import com.ebay.cloud.reparo.util.LOG;

/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

import java.io.Serializable;
import java.util.List;
import java.util.ArrayList;

/**
 * Implementation of ternary tree. A Ternary Tree is a data structure 
 * that behaves in a manner that is very similar to a HashMap.
 */
public class TernaryTree implements Serializable {
    private TernaryNode rootNode;
    private String description;
    public static final char MARKER_HIT_OPEN = '[';
    public static final char MARKER_HIT_CLOSE = ']';

    public TernaryTree(final String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }

    public TernaryNode getRoot() {
        return rootNode;
    }

    /**
     * Stores value in the TernaryTree. The value may be
     * retrieved using key.
     *
     * @param key   A string that indexes the object to be stored.
     * @param value The object to be stored in the tree.
     */
    public void put(String key, List value) {
        getOrCreateNode(key).data = value;
    }

    /**
     * Retrieve the object indexed by key.
     *
     * @param key A String index.
     * @return Object The object retrieved from the TernaryTree.
     */
    public List get(String key) {
        TernaryNode node = getNode(key);
        if (node == null)
            return null;
        return node.data;
    }
    public Object getValue(String key) {
        TernaryNode node = getNode(key);
        if (node == null)
            return null;
        List vlist = node.data;
        if (vlist != null && vlist.size() > 0)
            return vlist.get(0);
        return null;
    }

    /**
     * Removes value indexed by key. Also removes all nodes that
     * are rendered unnecessary by the removal of this data.
     *
     * @param key A string that indexes the object to be removed from the tree.
     */
    public void remove(String key) {
        deleteNode(getNode(key));
    }

    /**
     * Returns the Node indexed by key, or null if that node doesn't
     * exist. Search begins at root node.
     *
     * @param key An index that points to the desired node.
     * @return TernaryNode The node object indexed by key. This object 
     * is an instance of an inner class named TernaryTree.TernaryNode.
     */
    public TernaryNode getNode(String key) {
        return getNode(key, rootNode);
    }

    /**
     * Returns the Node indexed by key, or null if that node doesn't exist. Search begins at root node.
     *
     * @param key       An index that points to the desired node.
     * @param startNode The top node defining the subtree to be searched.
     * @return TernaryNode The node object indexed by key. This object 
     * is an instance of an inner class named TernaryTree.TernaryNode.
     */
    protected TernaryNode getNode(String key, TernaryNode startNode) {
        if (key == null || startNode == null || key.length() == 0)
            return null;
        TernaryNode currentNode = startNode;
        int charIndex = 0;
        while (true)
        {
            if (currentNode == null)
                return null;
            int charComp = CharUtility.compareCharsAlphabetically(key.charAt(charIndex), currentNode.splitchar);
            if (charComp == 0) {
                charIndex++;
                if (charIndex == key.length())
                    return currentNode;
                currentNode = currentNode.relatives[TernaryNode.EQKID];
            } else if (charComp < 0) {
                currentNode = currentNode.relatives[TernaryNode.LOKID];
            } else {
                // charComp must be greater than zero
                currentNode = currentNode.relatives[TernaryNode.HIKID];
            }
        }
    }

    /**
     * Returns the Node indexed by key, creating that node if it doesn't exist, and creating any required.
     * intermediate nodes if they don't exist.
     *
     * @param key A string that indexes the node that is returned.
     * @return TernaryNode The node object indexed by key. This object 
     * is an instance of an inner class named TernaryTree.TernaryNode.
     */
    protected TernaryNode getOrCreateNode(String key) throws NullPointerException, IllegalArgumentException {
        if (key == null)
            throw new NullPointerException("attempt to get or create node with null key");
        if (key.length() == 0)
            throw new IllegalArgumentException("attempt to get or create node with key of zero length");
        if (rootNode == null)
            rootNode = new TernaryNode(key.charAt(0), null);
        TernaryNode currentNode = rootNode;
        int charIndex = 0;
        while (true) {
            int charComp = CharUtility.compareCharsAlphabetically(key.charAt(charIndex), currentNode.splitchar);
            if (charComp == 0) {
                charIndex++;
                if (charIndex == key.length())
                    return currentNode;
                if (currentNode.relatives[TernaryNode.EQKID] == null)
                    currentNode.relatives[TernaryNode.EQKID] =
                            new TernaryNode(key.charAt(charIndex), currentNode);
                currentNode = currentNode.relatives[TernaryNode.EQKID];
            } else if (charComp < 0) {
                if (currentNode.relatives[TernaryNode.LOKID] == null)
                    currentNode.relatives[TernaryNode.LOKID] =
                            new TernaryNode(key.charAt(charIndex), currentNode);
                currentNode = currentNode.relatives[TernaryNode.LOKID];
            } else {
                // charComp must be greater than zero
                if (currentNode.relatives[TernaryNode.HIKID] == null)
                    currentNode.relatives[TernaryNode.HIKID] =
                            new TernaryNode(key.charAt(charIndex), currentNode);
                currentNode = currentNode.relatives[TernaryNode.HIKID];
            }
        }
    }

    /*  Deletes the node passed in as an argument to this method. If this node has non-null data, then both the node and the data will be deleted.
     *   Also deletes any other nodes in the tree that are no longer needed after the deletion of the node first passed in as an argument to this method.
     */
    private void deleteNode(TernaryNode nodeToDelete) {
        if (nodeToDelete == null)
            return;
        nodeToDelete.data = null;
        while (nodeToDelete != null) {
            nodeToDelete = deleteNodeRecursion(nodeToDelete);
        }
    }

    private TernaryNode deleteNodeRecursion(TernaryNode currentNode) {
        // To delete a node, first set its data to null, then pass it into this method, then pass the node returned by this method into this method
        // (make sure you don't delete the data of any of the nodes returned from this method!)
        // and continue in this fashion until the node returned by this method is null.
        // The TernaryNode instance returned by this method will be next node to be operated on by deleteNodeRecursion.
        // (This emulates recursive method call while avoiding the JVM overhead normally associated with a recursive method.)
        if (currentNode == null)
            return null;
        if (currentNode.relatives[TernaryNode.EQKID] != null || currentNode.data != null)
            return null; // can't delete this node if it has a non-null eq kid or data

        TernaryNode currentParent = currentNode.relatives[TernaryNode.PARENT];

        // if we've made it this far, then we know the currentNode isn't null, but its data and equal kid are null, so we can delete the current node
        // (before deleting the current node, we'll move any lower nodes higher in the tree)
        boolean lokidNull = (currentNode.relatives[TernaryNode.LOKID] == null);
        boolean hikidNull = (currentNode.relatives[TernaryNode.HIKID] == null);

        // now find out what kind of child current node is
        int childType;
        if (currentParent.relatives[TernaryNode.LOKID] == currentNode) {
            childType = TernaryNode.LOKID;
        } else if (currentParent.relatives[TernaryNode.EQKID] == currentNode) {
            childType = TernaryNode.EQKID;
        } else if (currentParent.relatives[TernaryNode.HIKID] == currentNode) {
            childType = TernaryNode.HIKID;
        } else {
            // if this executes, then current node is root node
            rootNode = null;
            return null;
        }

        if (lokidNull && hikidNull) {
            // if we make it to here, all three kids are null and we can just delete this node
            currentParent.relatives[childType] = null;
            return currentParent;
        }
        // if we make it this far, we know that EQKID is null, and either HIKID or LOKID is null, or both HIKID and LOKID are NON-null
        if (lokidNull) {
            currentParent.relatives[childType] = currentNode.relatives[TernaryNode.HIKID];
            currentNode.relatives[TernaryNode.HIKID].relatives[TernaryNode.PARENT] = currentParent;
            return currentParent;
        }
        if (hikidNull) {
            currentParent.relatives[childType] = currentNode.relatives[TernaryNode.LOKID];
            currentNode.relatives[TernaryNode.LOKID].relatives[TernaryNode.PARENT] = currentParent;
            return currentParent;
        }

        int deltaHi = currentNode.relatives[TernaryNode.HIKID].splitchar - currentNode.splitchar;
        int deltaLo = currentNode.splitchar - currentNode.relatives[TernaryNode.LOKID].splitchar;
        int movingKid;
        TernaryNode targetNode;
        // if deltaHi is equal to deltaLo, then choose one of them at random, and make it "further away" from the current node's splitchar
        if (deltaHi == deltaLo) {
            if (Math.random() < 0.5) {
                deltaHi++;
            } else {
                deltaLo++;
            }
        }

        if (deltaHi > deltaLo) {
            movingKid = TernaryNode.HIKID;
            targetNode = currentNode.relatives[TernaryNode.LOKID];
        } else {
            movingKid = TernaryNode.LOKID;
            targetNode = currentNode.relatives[TernaryNode.HIKID];
        }

        while (targetNode.relatives[movingKid] != null)
            targetNode = targetNode.relatives[movingKid];
        // now targetNode.relatives[movingKid] is null, and we can put the moving kid into it.
        targetNode.relatives[movingKid] = currentNode.relatives[movingKid];

        // now we need to put the target node where the current node used to be
        currentParent.relatives[childType] = targetNode;
        targetNode.relatives[TernaryNode.PARENT] = currentParent;

        if (!lokidNull)
            currentNode.relatives[TernaryNode.LOKID] = null;
        if (!hikidNull)
            currentNode.relatives[TernaryNode.HIKID] = null;

        // note that the statements above ensure currentNode is completely dereferenced, and so it will be garbage collected

        return currentParent;
    }


    /**
     * Returns the key that indexes the node argument.
     *
     * @param node The node whose index is to be calculated.
     * @return String The string that indexes the node argument.
     */
    protected String getKey(TernaryNode node) {
        StringBuffer getKeyBuffer = new StringBuffer();
        getKeyBuffer.append(node.splitchar);
        TernaryNode currentNode, lastNode;
        currentNode = node.relatives[TernaryNode.PARENT];
        lastNode = node;
        while (currentNode != null)
        {
            if (currentNode.relatives[TernaryNode.EQKID] == lastNode)
                getKeyBuffer.append(currentNode.splitchar);
            lastNode = currentNode;
            currentNode = currentNode.relatives[TernaryNode.PARENT];
        }
        getKeyBuffer.reverse();
        return getKeyBuffer.toString();
    }

    /**
     * Returns the total number of nodes in the tree. Counts nodes whether or not they have data.
     *
     * @return int The total number of nodes in the tree.
     */
    public int numNodes() {
        return numNodes(rootNode);
    }

    /**
     * Returns the total number of nodes in the subtree below and including startingNode. Counts nodes whether or not they have data.
     *
     * @param startingNode The top node of the subtree. The node that defines the subtree.
     * @return int The total number of nodes in the subtree.
     */
    protected int numNodes(TernaryNode startingNode) {
        return recursiveNodeCalculator(startingNode, false);
    }

    /**
     * Returns the number of nodes in the tree that have non-null data.
     *
     * @return int The number of nodes in the tree that have non-null data.
     */
    public int numDataNodes() {
        return numDataNodes(rootNode);
    }

    /**
     * Returns the number of nodes in the subtree below and including startingNode. Counts only nodes that have non-null data.
     *
     * @param startingNode The top node of the subtree. The node that defines the subtree.
     * @return int The total number of nodes in the subtree.
     */
    protected int numDataNodes(TernaryNode startingNode) {
        return recursiveNodeCalculator(startingNode, true);
    }

    private int recursiveNodeCalculator(TernaryNode currentNode, boolean checkData) {
        if (currentNode == null)
            return 0;
        int sum = 0;
        sum += recursiveNodeCalculator(currentNode.relatives[TernaryNode.LOKID], checkData);
        sum += recursiveNodeCalculator(currentNode.relatives[TernaryNode.EQKID], checkData);
        sum += recursiveNodeCalculator(currentNode.relatives[TernaryNode.HIKID], checkData);
        if (checkData) {
            if (currentNode.data != null)
                sum++;
        } else {
            sum++;
        }

        return sum;
    }

    /**
     * Prints entire tree structure to standard output, beginning with the root node and workind down.
     */
    protected void printTree() {
        if (rootNode == null) {
            LOG.DEBUG(this, "tree is empty");
            return;
        }
        LOG.DEBUG(this, "Here's the entire tree structure:");
        printNodeRecursion(rootNode);
    }

    /**
     * Prints subtree structure to standard output, beginning with startingNode and workind down.
     */
    protected void printTree(TernaryNode startingNode) {
        LOG.DEBUG(this, "");
        if (rootNode == null) {
            LOG.DEBUG(this, "subtree is empty");
            return;
        }
        LOG.DEBUG(this, "Here's the entire subtree structure:");
        printNodeRecursion(startingNode);
    }

    /**
     * Recursive method used to print out tree or subtree structure.
     */
    private void printNodeRecursion(TernaryNode currentNode) {
        if (currentNode == null)
            return;
        LOG.DEBUG(this, "");
        LOG.DEBUG(this, "( keys are delimited by vertical lines: |example key| )");
        LOG.DEBUG(this, "info for node   |" + getKey(currentNode) + "|         node data: " + currentNode.data);
        if (currentNode.relatives[TernaryNode.PARENT] == null) {
            LOG.DEBUG(this, "parent null");
        } else {
            LOG.DEBUG(this, 
                    "parent key   |"
                    + getKey(currentNode.relatives[TernaryNode.PARENT])
                    + "|       parent data: "
                    + currentNode.relatives[TernaryNode.PARENT].data);
        }
        if (currentNode.relatives[TernaryNode.LOKID] == null) {
            LOG.DEBUG(this, "lokid null");
        } else {
            LOG.DEBUG(this, 
                    "lokid key   |"
                    + getKey(currentNode.relatives[TernaryNode.LOKID])
                    + "|       lo kid data: "
                    + currentNode.relatives[TernaryNode.LOKID].data);
        }
        if (currentNode.relatives[TernaryNode.EQKID] == null) {
            LOG.DEBUG(this, "eqkid null");
        } else {
            LOG.DEBUG(this, 
                    "eqkid key   |"
                    + getKey(currentNode.relatives[TernaryNode.EQKID])
                    + "|       equal kid data: "
                    + currentNode.relatives[TernaryNode.EQKID].data);
        }
        if (currentNode.relatives[TernaryNode.HIKID] == null) {
            LOG.DEBUG(this, "hikid null");
        } else {
            LOG.DEBUG(this, 
                    "hikid key   |"
                    + getKey(currentNode.relatives[TernaryNode.HIKID])
                    + "|       hi kid data: "
                    + currentNode.relatives[TernaryNode.HIKID].data);
        }
        printNodeRecursion(currentNode.relatives[TernaryNode.LOKID]);
        printNodeRecursion(currentNode.relatives[TernaryNode.EQKID]);
        printNodeRecursion(currentNode.relatives[TernaryNode.HIKID]);
    }
}
