// SPDX-License-Identifier: MIT
pragma solidity 0.8.26;

import {IERC1155} from "@openzeppelin/contracts/token/ERC1155/IERC1155.sol";
import {ERC1155Holder} from "@openzeppelin/contracts/token/ERC1155/utils/ERC1155Holder.sol";
import {ReentrancyGuard} from "@openzeppelin/contracts/utils/ReentrancyGuard.sol";

/// @notice Fixed-price market for one ERC-1155 collection. Unit prices are denominated in wei.
contract BrokerchainNFTMarket is ERC1155Holder, ReentrancyGuard {
    struct Listing {
        address seller;
        uint256 tokenId;
        uint256 remaining;
        uint256 unitPrice;
    }

    IERC1155 public immutable collection;
    uint256 private _lastListingId;
    mapping(uint256 listingId => Listing listing) public listings;
    mapping(address seller => uint256 amount) public proceeds;

    error InvalidCollection();
    error InvalidQuantity();
    error InvalidPrice();
    error ListingNotFound();
    error SellerOnly();
    error SelfPurchase();
    error IncorrectPayment(uint256 expected, uint256 received);
    error UnexpectedTokenTransfer();
    error InvalidRecipient();
    error NoProceeds();
    error PaymentFailed();

    event Listed(uint256 indexed listingId, address indexed seller, uint256 indexed tokenId,
        uint256 quantity, uint256 unitPrice);
    event Purchased(uint256 indexed listingId, address indexed buyer, uint256 quantity,
        uint256 cost, uint256 remaining);
    event Cancelled(uint256 indexed listingId, uint256 returnedQuantity);
    event ProceedsWithdrawn(address indexed seller, address indexed recipient, uint256 amount);

    constructor(IERC1155 collection_) {
        if (address(collection_).code.length == 0 || !collection_.supportsInterface(type(IERC1155).interfaceId)) {
            revert InvalidCollection();
        }
        collection = collection_;
    }

    /// @notice Creates a distinct order and moves the listed quantity into escrow.
    function listNFT(uint256 tokenId, uint256 quantity, uint256 unitPrice)
        external
        nonReentrant
        returns (uint256 listingId)
    {
        if (quantity == 0) revert InvalidQuantity();
        if (unitPrice == 0 || unitPrice > type(uint256).max / quantity) revert InvalidPrice();

        listingId = ++_lastListingId;
        listings[listingId] = Listing(msg.sender, tokenId, quantity, unitPrice);
        collection.safeTransferFrom(msg.sender, address(this), tokenId, quantity, "");
        emit Listed(listingId, msg.sender, tokenId, quantity, unitPrice);
    }

    /// @notice Purchases some or all of an order, crediting the seller in native currency.
    function buyNFT(uint256 listingId, uint256 quantity) external payable nonReentrant {
        Listing storage listing = listings[listingId];
        address seller = listing.seller;
        if (seller == address(0)) revert ListingNotFound();
        if (seller == msg.sender) revert SelfPurchase();
        if (quantity == 0 || quantity > listing.remaining) revert InvalidQuantity();

        uint256 cost = quantity * listing.unitPrice;
        if (msg.value != cost) revert IncorrectPayment(cost, msg.value);

        uint256 tokenId = listing.tokenId;
        uint256 remaining = listing.remaining - quantity;
        if (remaining == 0) {
            delete listings[listingId];
        } else {
            listing.remaining = remaining;
        }
        proceeds[seller] += cost;

        collection.safeTransferFrom(address(this), msg.sender, tokenId, quantity, "");
        emit Purchased(listingId, msg.sender, quantity, cost, remaining);
    }

    /// @notice Returns the unsold balance of an order to its seller.
    function unlistNFT(uint256 listingId) external nonReentrant {
        Listing memory listing = listings[listingId];
        if (listing.seller == address(0)) revert ListingNotFound();
        if (listing.seller != msg.sender) revert SellerOnly();

        delete listings[listingId];
        collection.safeTransferFrom(address(this), msg.sender, listing.tokenId, listing.remaining, "");
        emit Cancelled(listingId, listing.remaining);
    }

    function withdrawProceeds(address payable recipient) external nonReentrant {
        if (recipient == address(0) || recipient == address(this)) revert InvalidRecipient();
        uint256 amount = proceeds[msg.sender];
        if (amount == 0) revert NoProceeds();

        proceeds[msg.sender] = 0;
        (bool paid,) = recipient.call{value: amount}("");
        if (!paid) revert PaymentFailed();
        emit ProceedsWithdrawn(msg.sender, recipient, amount);
    }

    function onERC1155Received(address operator, address, uint256, uint256, bytes memory)
        public
        view
        override
        returns (bytes4)
    {
        if (msg.sender != address(collection) || operator != address(this)) revert UnexpectedTokenTransfer();
        return this.onERC1155Received.selector;
    }

    function onERC1155BatchReceived(address, address, uint256[] memory, uint256[] memory, bytes memory)
        public
        pure
        override
        returns (bytes4)
    {
        revert UnexpectedTokenTransfer();
    }
}
