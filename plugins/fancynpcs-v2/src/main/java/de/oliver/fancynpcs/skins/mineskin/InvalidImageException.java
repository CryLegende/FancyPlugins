package de.oliver.fancynpcs.skins.mineskin;

/** MineSkin answered that the address does not lead to a skin image: asking again gives the same answer. */
public class InvalidImageException extends RuntimeException {

    public InvalidImageException(String message) {
        super(message);
    }
}
